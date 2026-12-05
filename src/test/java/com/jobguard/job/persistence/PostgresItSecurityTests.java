package com.jobguard.job.persistence;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Local policy checks only. No driver, pool, DNS or socket creation. */
class PostgresItSecurityTests {
    @Test
    void tlsPropertiesArePinnedAndFreshRegardlessOfBackendTlsOrCallerMutation() {
        var settings = PostgresItSettings.evaluate(execute(), true).settings().orElseThrow();
        var properties = PostgresItConnections.driverProperties(settings);
        assertThat(properties.getProperty("sslmode")).isEqualTo("verify-full");
        assertThat(properties.getProperty("sslfactory")).isEqualTo("org.postgresql.ssl.LibPQFactory");
        assertThat(properties.getProperty("sslhostnameverifier")).isEqualTo("org.postgresql.ssl.PGjdbcHostnameVerifier");
        assertThat(properties.getProperty("gssEncMode")).isEqualTo("disable");
        properties.setProperty("sslmode", "disable");
        assertThat(PostgresItConnections.driverProperties(settings).getProperty("sslmode")).isEqualTo("verify-full");
    }

    @ParameterizedTest
    @ValueSource(strings = {"prefer", "allow", "verify-ca", "disable", "require"})
    void rejectsAllNonHostnameVerifyingTlsModes(String mode) {
        var values = execute();
        values.put("JOBGUARD_IT_JDBC_URL", "jdbc:postgresql://example.invalid/jobguard_it_synthetic?sslmode=" + mode);
        assertThatThrownBy(() -> PostgresItSettings.evaluate(values, true))
                .isInstanceOf(PostgresItSettings.Refusal.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"sslfactory=org.postgresql.ssl.NonValidatingFactory", "sslhostnameverifier=unsafe",
            "socketFactory=unsafe", "service=unexpected", "options=-c%20role=unsafe"})
    void rejectsUrlPropertyOverrides(String override) {
        var values = execute();
        values.put("JOBGUARD_IT_JDBC_URL", "jdbc:postgresql://example.invalid/jobguard_it_synthetic?sslmode=verify-full&" + override);
        assertThatThrownBy(() -> PostgresItSettings.evaluate(values, true))
                .isInstanceOf(PostgresItSettings.Refusal.class).hasMessageNotContaining(override);
    }

    @Test
    void assessmentAndExecutionCannotAuthorizeEachOther() {
        var execution = execute();
        assertThat(PostgresItSettings.evaluateAssessment(execution, true).settings()).isEmpty();
        var assessment = assess();
        assertThat(PostgresItSettings.evaluate(assessment, true).settings()).isEmpty();
        assertThat(PostgresItSettings.evaluateAssessment(assessment, false).settings()).isEmpty();
        assertThat(PostgresItSettings.evaluateAssessment(assessment, true).settings().orElseThrow().mode())
                .isEqualTo(PostgresItSettings.Mode.ASSESS);
        assessment.put("JOBGUARD_IT_AUTHORIZED", "true");
        assertThatThrownBy(() -> PostgresItSettings.evaluateAssessment(assessment, true))
                .isInstanceOf(PostgresItSettings.Refusal.class);
        execution.put("JOBGUARD_IT_ASSESSMENT_AUTHORIZED", "true");
        assertThatThrownBy(() -> PostgresItSettings.evaluate(execution, true))
                .isInstanceOf(PostgresItSettings.Refusal.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "false", "TRUE", "yes"})
    void absentOrInvalidAssessmentConsentNeverAuthorizesConnection(String value) {
        var values = assess();
        values.put("JOBGUARD_IT_ASSESSMENT_AUTHORIZED", value);
        assertThat(PostgresItSettings.evaluateAssessment(values, true).settings()).isEmpty();
        values.remove("JOBGUARD_IT_ASSESSMENT_AUTHORIZED");
        assertThat(PostgresItSettings.evaluateAssessment(values, true).settings()).isEmpty();
    }

    @Test
    void missingOrIncorrectModeCannotAuthorizeEitherOperation() {
        for (String value : new String[] {"", "unexpected", "assess"}) {
            var values = execute();
            values.put("JOBGUARD_IT_MODE", value);
            assertThat(PostgresItSettings.evaluate(values, true).settings()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"neon_superuser", "supabase_admin", "pg_read_all_data", "pg_write_all_data",
            "pg_execute_server_program", "pg_monitor", "rds_superuser", "azure_pg_admin"})
    void rejectsAdministrativeOrBroadPredefinedRoleMembership(String name) {
        assertThat(new PostgresItPreflight.Role(name, false, false, false, false, false).unsafe()).isTrue();
    }

    @Test
    void rejectsEveryDangerousAttributeAndAllowsOnlyScopedOrdinaryOwner() {
        for (int attribute = 0; attribute < 5; attribute++) {
            assertThat(new PostgresItPreflight.Role("ordinary", attribute == 0, attribute == 1,
                    attribute == 2, attribute == 3, attribute == 4).unsafe()).isTrue();
        }
        assertThat(new PostgresItPreflight.Role("ordinary", false, false, false, false, false).unsafe()).isFalse();
        assertThat(new PostgresItPreflight.Role("pg_database_owner", false, false, false, false, false).unsafe()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void profileCombinationNeverCrossAuthorizesAssessmentAndMigration(boolean execution, boolean assessment) {
        var executionGate = PostgresItSettings.forProfiles(execute(), PostgresItSettings.Mode.EXECUTE,
                execution, assessment);
        var assessmentGate = PostgresItSettings.forProfiles(assess(), PostgresItSettings.Mode.ASSESS,
                execution, assessment);
        assertThat(executionGate.settings().isPresent()).isEqualTo(execution && !assessment);
        assertThat(assessmentGate.settings().isPresent()).isEqualTo(assessment && !execution);
        // Even with its profile active, each mode still needs its own valid authorization.
        var noConsent = assess();
        noConsent.remove("JOBGUARD_IT_ASSESSMENT_AUTHORIZED");
        assertThat(PostgresItSettings.forProfiles(noConsent, PostgresItSettings.Mode.ASSESS,
                execution, assessment).settings()).isEmpty();
    }

    @Test
    void explicitLoggingOverridesCannotKeepConnectionDiagnosticsEnabled() {
        var context = new ch.qos.logback.classic.LoggerContext();
        var logger = context.getLogger("com.zaxxer.hikari.HikariConfig");
        var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        appender.setContext(context);
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(ch.qos.logback.classic.Level.DEBUG);
        logger.debug("safe marker");
        assertThat(appender.list).hasSize(1);
        PostgresItConnections.silenceSlf4j(context);
        logger.error("synthetic private diagnostics must not escape");
        assertThat(logger.isErrorEnabled()).isFalse();
        assertThat(appender.isStarted()).isFalse();
        assertThat(appender.list).hasSize(1);
        assertThat(context.getLogger("org.springframework.jdbc.newLogger").isDebugEnabled()).isFalse();
    }

    @Test
    void unsupportedLoggingBackendFailsBeforePoolSetup() {
        var unsupported = org.mockito.Mockito.mock(org.slf4j.ILoggerFactory.class);
        assertThatThrownBy(() -> PostgresItConnections.silenceSlf4j(unsupported))
                .isInstanceOf(PostgresItSettings.Refusal.class).hasMessageContaining("Unsupported logging backend");
    }

    static HashMap<String, String> execute() {
        return new HashMap<>(Map.of(
                "JOBGUARD_IT_JDBC_URL", "jdbc:postgresql://example.invalid/jobguard_it_synthetic?sslmode=verify-full",
                "JOBGUARD_IT_DB_USERNAME", "synthetic-user", "JOBGUARD_IT_DB_PASSWORD", "synthetic-placeholder",
                "JOBGUARD_IT_AUTHORIZED", "true", "JOBGUARD_IT_DISPOSABLE_CONFIRMED", "true",
                "JOBGUARD_IT_EXPECTED_DATABASE", "jobguard_it_synthetic", "JOBGUARD_IT_EXPECTED_HOST", "example.invalid",
                "JOBGUARD_IT_MODE", "execute"));
    }

    static HashMap<String, String> assess() {
        var values = execute();
        values.remove("JOBGUARD_IT_AUTHORIZED");
        values.put("JOBGUARD_IT_MODE", "assess");
        values.put("JOBGUARD_IT_ASSESSMENT_AUTHORIZED", "true");
        return values;
    }
}
