package com.jobguard.job.persistence;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.SQLException;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** JDBC test doubles verify orchestration only, never PostgreSQL semantics. */
class PostgresItAssessmentTests {
    @Test
    void assessmentRollsBackReadOnlySnapshotAndNeverCommitsOrLoadsMigration() throws Exception {
        var connection = catalog(true);
        var statement = connection.createStatement();
        clearInvocations(connection);
        var settings = settings();
        var report = PostgresItAssessment.run(connection, settings);
        var order = inOrder(connection, statement);
        order.verify(connection).setReadOnly(true);
        order.verify(connection).setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
        order.verify(connection).setAutoCommit(false);
        order.verify(connection).createStatement();
        order.verify(statement).execute("SET TRANSACTION READ ONLY");
        verify(connection).rollback();
        verify(connection, never()).commit();
        var queries = ArgumentCaptor.forClass(String.class);
        verify(connection, times(2)).prepareStatement(queries.capture());
        assertThat(queries.getAllValues()).allSatisfy(sql ->
                assertThat(sql.stripLeading().startsWith("WITH RECURSIVE")
                        || sql.stripLeading().startsWith("SELECT")).isTrue());
        verify(statement).close();
        verifyNoMoreInteractions(statement);
        var rendered = report.summary();
        assertThat(report.blockers()).isEmpty();
        assertThat(report.backendTls()).isFalse();
        assertThat(rendered).contains("migrationExecuted=false", "verify-full")
                .doesNotContain(settings.url(), settings.password(), settings.username(), settings.host(), settings.database());
    }

    @Test
    void assessmentRefusesServerNotConfirmingReadOnlyAndStillRollsBack() throws Exception {
        var connection = catalog(false);
        assertThatThrownBy(() -> PostgresItAssessment.run(connection, settings()))
                .isInstanceOf(PostgresItSettings.Refusal.class).hasMessageContaining("read-only");
        verify(connection).rollback();
        verify(connection, never()).commit();
    }

    @Test
    void assessmentAndMigrationRejectTheOtherModesBeforeAnyJdbcOperation() throws Exception {
        var connection = mock(Connection.class);
        var execute = PostgresItSettings.evaluate(PostgresItSecurityTests.execute(), true).settings().orElseThrow();
        assertThatThrownBy(() -> PostgresItAssessment.run(connection, execute))
                .isInstanceOf(PostgresItSettings.Refusal.class);
        assertThatThrownBy(() -> PostgresItPreflight.verify(connection, settings()))
                .isInstanceOf(PostgresItSettings.Refusal.class);
        verifyNoInteractions(connection);
    }

    @Test
    void catalogFailureRollsBackWithoutFallbackOrCommit() throws Exception {
        var connection = mock(Connection.class);
        when(connection.createStatement()).thenReturn(mock(Statement.class));
        when(connection.prepareStatement(anyString())).thenThrow(new SQLException("synthetic private details"));
        assertThatThrownBy(() -> PostgresItAssessment.run(connection, settings())).isInstanceOf(SQLException.class);
        verify(connection).rollback();
        verify(connection, never()).commit();
    }

    @Test
    void redactedReportListsBlockersWithoutPrincipalOrTargetValues() {
        var settings = settings();
        var snapshot = new PostgresItPreflight.Snapshot(settings.database(), settings.username(), false,
                false, true, 3, 0, null, 2, 0, 1, false, true, true);
        var report = PostgresItAssessment.report(snapshot, settings);
        assertThat(report.blockers()).contains(PostgresItPreflight.Blocker.ADMINISTRATIVE_ROLE,
                PostgresItPreflight.Blocker.OWNERSHIP, PostgresItPreflight.Blocker.EXISTING_JOBGUARD);
        assertThat(report.summary()).doesNotContain(settings.url(), settings.username(), settings.password());
        assertThat(snapshot.toString()).doesNotContain(settings.username(), settings.database());
    }

    @Test
    void reachableAdministrativeRoleReturnedAfterOrdinaryLoginBlocksEligibility() throws Exception {
        var connection = catalog(true, true);
        var report = PostgresItAssessment.run(connection, settings());
        assertThat(report.roleSafe()).isFalse();
        assertThat(report.blockers()).contains(PostgresItPreflight.Blocker.ADMINISTRATIVE_ROLE);
        verify(connection).rollback();
        verify(connection, never()).commit();
    }

    @ParameterizedTest
    @ValueSource(strings = {"readOnly", "isolation", "autoCommit"})
    void partialSetupFailureStillAttemptsRollbackWithoutCatalogQueries(String stage) throws Exception {
        var connection = mock(Connection.class);
        var failure = new SQLException("synthetic setup details", "08001");
        switch (stage) {
            case "readOnly" -> doThrow(failure).when(connection).setReadOnly(true);
            case "isolation" -> doThrow(failure).when(connection).setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            case "autoCommit" -> doThrow(failure).when(connection).setAutoCommit(false);
            default -> throw new AssertionError();
        }
        assertThatThrownBy(() -> PostgresItAssessment.run(connection, settings())).isSameAs(failure);
        verify(connection).rollback();
        verify(connection, never()).commit();
        verify(connection, never()).createStatement();
        verify(connection, never()).prepareStatement(anyString());
    }

    @Test
    void rollbackFailureCannotTurnAssessmentIntoSuccessOrMaskOriginalFailure() throws Exception {
        var connection = catalog(true);
        doThrow(new SQLException("synthetic rollback details", "08006")).when(connection).rollback();
        assertThatThrownBy(() -> PostgresItAssessment.run(connection, settings()))
                .isInstanceOf(SQLException.class).hasMessage("synthetic rollback details");
        verify(connection, never()).commit();
        var failed = mock(Connection.class);
        var setupFailure = new SQLException("synthetic setup details", "08001");
        var rollbackFailure = new SQLException("synthetic rollback details", "08006");
        doThrow(setupFailure).when(failed).setReadOnly(true);
        doThrow(rollbackFailure).when(failed).rollback();
        assertThatThrownBy(() -> PostgresItAssessment.run(failed, settings())).isSameAs(setupFailure);
        assertThat(setupFailure.getSuppressed()).containsExactly(rollbackFailure);
        var handler = new PostgresPersistenceIT.RedactedFailures();
        var rendered = org.assertj.core.api.Assertions.catchThrowable(() ->
                handler.handleTestExecutionException(null, setupFailure));
        assertThat(rendered).hasMessageContaining("SQLSTATE=08001").hasMessageNotContaining("synthetic").hasNoCause();
        assertThat(rendered.getSuppressed()).isEmpty();
    }

    private PostgresItSettings.Settings settings() {
        return PostgresItSettings.evaluateAssessment(PostgresItSecurityTests.assess(), true).settings().orElseThrow();
    }

    private Connection catalog(boolean readOnly) throws Exception {
        return catalog(readOnly, false);
    }

    private Connection catalog(boolean readOnly, boolean dangerousMembership) throws Exception {
        var connection = mock(Connection.class);
        when(connection.createStatement()).thenReturn(mock(Statement.class));
        var roleQuery = mock(PreparedStatement.class);
        var catalogQuery = mock(PreparedStatement.class);
        var roles = mock(ResultSet.class);
        var catalog = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(roleQuery, catalogQuery);
        when(roleQuery.executeQuery()).thenReturn(roles);
        when(catalogQuery.executeQuery()).thenReturn(catalog);
        if (dangerousMembership) {
            when(roles.next()).thenReturn(true, true, false);
            when(roles.getString("rolname")).thenReturn("ordinary", "neon_superuser");
        } else {
            when(roles.next()).thenReturn(true, false);
            when(roles.getString("rolname")).thenReturn("ordinary");
        }
        when(catalog.next()).thenReturn(true);
        when(catalog.getString("database_name")).thenReturn(settings().database());
        when(catalog.getString("username")).thenReturn(settings().username());
        when(catalog.getBoolean("database_owner")).thenReturn(true);
        when(catalog.getBoolean("can_create_schema")).thenReturn(true);
        when(catalog.getBoolean("session_identity_matches")).thenReturn(true);
        when(catalog.getBoolean("read_only")).thenReturn(readOnly);
        when(catalog.getObject("tls")).thenReturn(false);
        return connection;
    }
}
