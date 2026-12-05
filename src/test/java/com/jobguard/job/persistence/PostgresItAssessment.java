package com.jobguard.job.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Read-only assessment. No migration runner, SQL resource, DML repository, or commit path. */
final class PostgresItAssessment {

    record Report(boolean identityMatches, boolean owner, boolean roleSafe, boolean schemaCreationAllowed,
                  long otherSchemas, long publicObjects, long otherSessions, long largeObjects,
                  Boolean backendTls, PostgresItSettings.Transport transport, List<PostgresItPreflight.Blocker> blockers) {
        Report { blockers = List.copyOf(blockers); }

        String summary() {
            String clientTransport = transport == PostgresItSettings.Transport.LOCAL_LOOPBACK
                    ? "transport=local-loopback; clientTLS=false (non-TLS loopback)"
                    : "transport=remote-tls; clientTLS=pgJDBC verify-full enforced";
            return "PostgreSQL read-only assessment [identities/credentials redacted]: "
                    + clientTransport + "; backendTLS=" + backendTls
                    + "; identityMatches=" + identityMatches + "; databaseOwner=" + owner
                    + "; roleSafe=" + roleSafe + "; schemaCreationAllowed=" + schemaCreationAllowed
                    + "; otherSchemas=" + otherSchemas + "; publicObjects=" + publicObjects
                    + "; otherClients=" + otherSessions + "; largeObjects=" + largeObjects
                    + "; migrationBlockers=" + blockers + "; migrationExecuted=false";
        }
    }

    static Report run(Connection connection, PostgresItSettings.Settings settings) throws SQLException {
        if (settings.mode() != PostgresItSettings.Mode.ASSESS) {
            throw new PostgresItSettings.Refusal("Read-only assessment requires its separate authorization mode");
        }
        Throwable primaryFailure = null;
        try {
            connection.setReadOnly(true);
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("SET TRANSACTION READ ONLY");
            }
            var snapshot = PostgresItPreflight.inspect(connection);
            if (!snapshot.readOnly()) {
                throw new PostgresItSettings.Refusal("Server did not confirm a read-only assessment transaction");
            }
            return report(snapshot, settings);
        } catch (SQLException | RuntimeException | Error failure) {
            primaryFailure = failure;
            throw failure;
        } finally {
            // Include partial setup failures; never commit or transition into migration.
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                if (primaryFailure == null) {
                    throw rollbackFailure;
                }
                if (rollbackFailure != primaryFailure) primaryFailure.addSuppressed(rollbackFailure);
            }
        }
    }

    static Report report(PostgresItPreflight.Snapshot snapshot, PostgresItSettings.Settings settings) {
        var blockers = PostgresItPreflight.blockers(snapshot, settings);
        return new Report(!blockers.contains(PostgresItPreflight.Blocker.IDENTITY), snapshot.databaseOwner(),
                !blockers.contains(PostgresItPreflight.Blocker.ADMINISTRATIVE_ROLE), snapshot.canCreateSchema(),
                snapshot.otherSchemas(), snapshot.publicObjects(), snapshot.otherSessions(), snapshot.largeObjects(),
                snapshot.tls(), settings.transport(), blockers);
    }
}
