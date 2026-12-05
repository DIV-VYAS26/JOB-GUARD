package com.jobguard.job.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Catalog inspection only. Real callers exclusively use the validated transport connection factory. */
final class PostgresItPreflight {

    record Snapshot(String database, String username, boolean databaseOwner, boolean superuser,
                    boolean schemaExists, long otherSchemas, long publicObjects, Boolean tls, long otherSessions,
                    long largeObjects, long unsafeRoles, boolean canCreateSchema,
                    boolean sessionIdentityMatches, boolean readOnly) {
        // Existing pure snapshot tests default to a scoped owner with no memberships.
        Snapshot(String database, String username, boolean databaseOwner, boolean superuser,
                 boolean schemaExists, long otherSchemas, long publicObjects, Boolean tls,
                 long otherSessions, long largeObjects) {
            this(database, username, databaseOwner, superuser, schemaExists, otherSchemas,
                    publicObjects, tls, otherSessions, largeObjects, 0, true, true, false);
        }

        @Override
        public String toString() {
            return "Postgres catalog snapshot [identities redacted]";
        }
    }

    enum Blocker { IDENTITY, OWNERSHIP, ADMINISTRATIVE_ROLE, SCHEMA_CREATE_PRIVILEGE,
        EXISTING_JOBGUARD, NONEMPTY_OR_SHARED_DATABASE }

    static Snapshot inspect(Connection connection) throws SQLException {
        long unsafeRoles = inspectRoleRisks(connection);
        String sql = """
                SELECT current_database() AS database_name, current_user AS username,
                    d.datdba = r.oid AS database_owner, r.rolsuper AS superuser,
                    current_user = session_user AS session_identity_matches,
                    has_database_privilege(current_user, d.oid, 'CREATE') AS can_create_schema,
                    current_setting('transaction_read_only') = 'on' AS read_only,
                    to_regnamespace('jobguard') IS NOT NULL AS schema_exists,
                    (SELECT count(*) FROM pg_namespace
                     WHERE nspname !~ '^pg_' AND nspname NOT IN ('public', 'information_schema')) AS other_schemas,
                    ((SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                      WHERE n.nspname = 'public')
                     + (SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
                        WHERE n.nspname = 'public')
                     + (SELECT count(*) FROM pg_type t JOIN pg_namespace n ON n.oid = t.typnamespace
                        WHERE n.nspname = 'public')) AS public_objects,
                    (SELECT ssl FROM pg_stat_ssl WHERE pid = pg_backend_pid()) AS tls,
                    (SELECT count(*) FROM pg_stat_activity
                     WHERE datid = d.oid AND pid <> pg_backend_pid()
                       AND backend_type = 'client backend') AS other_sessions,
                    (SELECT count(*) FROM pg_largeobject_metadata) AS large_objects
                FROM pg_database d JOIN pg_roles r ON r.rolname = current_user
                WHERE d.datname = current_database()
                """;
        try (var statement = connection.prepareStatement(sql); var rs = statement.executeQuery()) {
            if (!rs.next()) {
                throw new PostgresItSettings.Refusal("Cannot establish database ownership/isolation");
            }
            return new Snapshot(rs.getString("database_name"), rs.getString("username"),
                    rs.getBoolean("database_owner"), rs.getBoolean("superuser"),
                    rs.getBoolean("schema_exists"), rs.getLong("other_schemas"),
                    rs.getLong("public_objects"), (Boolean) rs.getObject("tls"),
                    rs.getLong("other_sessions"), rs.getLong("large_objects"),
                    unsafeRoles, rs.getBoolean("can_create_schema"),
                    rs.getBoolean("session_identity_matches"), rs.getBoolean("read_only"));
        }
    }

    record Role(String name, boolean superuser, boolean createDatabase, boolean createRole,
                boolean replication, boolean bypassRls) {
        boolean unsafe() {
            return superuser || createDatabase || createRole || replication || bypassRls
                    || (name.startsWith("pg_") && !name.equals("pg_database_owner"))
                    || name.matches("^(neon_|supabase_|rds_|azure_).*");
        }

        @Override
        public String toString() { return "Postgres role [name redacted]"; }
    }

    private static long inspectRoleRisks(Connection connection) throws SQLException {
        // Traverse ALL reachable grants, including NOINHERIT roles that may allow SET ROLE.
        // UNION terminates cycles. Deliberately conservative across PostgreSQL versions.
        String sql = """
                WITH RECURSIVE reachable(oid) AS (
                    SELECT oid FROM pg_roles WHERE rolname = current_user
                    UNION
                    SELECT m.roleid FROM pg_auth_members m JOIN reachable p ON m.member = p.oid
                )
                SELECT r.rolname, r.rolsuper, r.rolcreatedb, r.rolcreaterole,
                       r.rolreplication, r.rolbypassrls
                FROM reachable p JOIN pg_roles r ON r.oid = p.oid
                """;
        long unsafe = 0;
        boolean found = false;
        try (var statement = connection.prepareStatement(sql); var rs = statement.executeQuery()) {
            while (rs.next()) {
                found = true;
                if (new Role(rs.getString("rolname"), rs.getBoolean("rolsuper"),
                        rs.getBoolean("rolcreatedb"), rs.getBoolean("rolcreaterole"),
                        rs.getBoolean("rolreplication"), rs.getBoolean("rolbypassrls")).unsafe()) {
                    unsafe++;
                }
            }
        }
        if (!found) throw new PostgresItSettings.Refusal("Cannot inspect effective role memberships");
        return unsafe;
    }

    static void verify(Connection connection, PostgresItSettings.Settings settings) throws SQLException {
        if (settings.mode() != PostgresItSettings.Mode.EXECUTE) {
            throw new PostgresItSettings.Refusal("Assessment authorization cannot authorize migration");
        }
        validate(inspect(connection), settings);
    }

    static List<Blocker> blockers(Snapshot snapshot, PostgresItSettings.Settings settings) {
        var blockers = new ArrayList<Blocker>();
        if (!Objects.equals(snapshot.database(), settings.database())
                || !Objects.equals(snapshot.username(), settings.username()) || !snapshot.sessionIdentityMatches()) {
            blockers.add(Blocker.IDENTITY);
        }
        if (!snapshot.databaseOwner()) blockers.add(Blocker.OWNERSHIP);
        if (snapshot.superuser() || snapshot.unsafeRoles() != 0) blockers.add(Blocker.ADMINISTRATIVE_ROLE);
        if (!snapshot.canCreateSchema()) blockers.add(Blocker.SCHEMA_CREATE_PRIVILEGE);
        if (snapshot.schemaExists()) blockers.add(Blocker.EXISTING_JOBGUARD);
        if (snapshot.otherSchemas() != 0 || snapshot.publicObjects() != 0
                || snapshot.otherSessions() != 0 || snapshot.largeObjects() != 0) {
            blockers.add(Blocker.NONEMPTY_OR_SHARED_DATABASE);
        }
        // Backend TLS describes a different hop behind a proxy. Client verify-full is
        // enforced remotely; only explicitly validated local loopback may use non-TLS.
        return List.copyOf(blockers);
    }

    static void validate(Snapshot snapshot, PostgresItSettings.Settings settings) {
        var blockers = blockers(snapshot, settings);
        if (!blockers.isEmpty()) {
            throw new PostgresItSettings.Refusal("PostgreSQL target refused: " + blockers);
        }
    }
}
