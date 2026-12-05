package com.jobguard.job.persistence;

import java.nio.file.Path;
import java.util.HashMap;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockConstruction;

/** Pure configuration/report tests; no valid connection factory invocation or PostgreSQL contact. */
class PostgresItLocalTests {

    @Test
    void exactExplicitLocalTargetUsesNonTlsWithBoundedDriverSettings() {
        var settings = localSettings();
        assertThat(settings.transport()).isEqualTo(PostgresItSettings.Transport.LOCAL_LOOPBACK);
        var properties = PostgresItConnections.driverProperties(settings);
        assertThat(properties.getProperty("sslmode")).isEqualTo("disable");
        assertThat(properties).doesNotContainKeys("sslfactory", "sslhostnameverifier", "sslrootcert", "socketFactory");
        assertThat(properties.getProperty("gssEncMode")).isEqualTo("disable");
        assertThat(properties.getProperty("readOnlyMode")).isEqualTo("transaction");
        assertThat(properties.getProperty("connectTimeout")).isEqualTo("5");
        assertThat(properties.getProperty("socketTimeout")).isEqualTo("20");
        properties.setProperty("sslmode", "require");
        assertThat(PostgresItConnections.driverProperties(settings).getProperty("sslmode")).isEqualTo("disable");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "jdbc:postgresql://localhost:55432/jobguard_it_local_001",
            "jdbc:postgresql://localhost.localdomain:55432/jobguard_it_local_001",
            "jdbc:postgresql://192.168.1.1:55432/jobguard_it_local_001",
            "jdbc:postgresql://example.invalid:55432/jobguard_it_local_001",
            "jdbc:postgresql://127.0.0.2:55432/jobguard_it_local_001",
            "jdbc:postgresql://127.1:55432/jobguard_it_local_001",
            "jdbc:postgresql://2130706433:55432/jobguard_it_local_001",
            "jdbc:postgresql://[::1]:55432/jobguard_it_local_001",
            "jdbc:postgresql://[::ffff:127.0.0.1]:55432/jobguard_it_local_001",
            "jdbc:postgresql://127.0.0.1:5432/jobguard_it_local_001",
            "jdbc:postgresql://127.0.0.1/jobguard_it_local_001",
            "jdbc:postgresql://127.0.0.1:055432/jobguard_it_local_001",
            "jdbc:postgresql://127.0.0.1:0/jobguard_it_local_001",
            "jdbc:postgresql://127.0.0.1:65536/jobguard_it_local_001",
            "jdbc:postgresql://127.0.0.1:55432/postgres",
            "jdbc:postgresql://127.0.0.1:55432/jobguard_it_local_002",
            "jdbc:postgresql://127.0.0.1:55432/jobguard_it_local_001/",
            "jdbc:postgresql://127.0.0.1:55432,example.invalid:55432/jobguard_it_local_001",
            "jdbc:postgresql:jobguard_it_local_001",
            "jdbc:postgresql:///jobguard_it_local_001",
            "jdbc:postgresql://%2Ftmp/jobguard_it_local_001",
            "jdbc:postgresql://127%2E0%2E0%2E1:55432/jobguard_it_local_001",
            "jdbc:postgresql://127.0.0.1:55432/jobguard_it_local_%30%30%31",
            "jdbc:postgresql://synthetic:private@127.0.0.1:55432/jobguard_it_local_001",
            "jdbc:postgresql://127.0.0.1:55432/jobguard_it_local_001#fragment"
    })
    void rejectsEveryUnapprovedLocalUrlWithoutEchoingIt(String url) {
        var values = local();
        values.put("JOBGUARD_IT_JDBC_URL", url);
        assertThatThrownBy(() -> PostgresItSettings.evaluate(values, true))
                .isInstanceOf(PostgresItSettings.Refusal.class).hasMessageNotContaining(url).hasMessageNotContaining("private");
    }

    @ParameterizedTest
    @ValueSource(strings = {"sslmode=disable", "sslmode=verify-full", "ssl=true",
            "sslfactory=unsafe", "sslhostnameverifier=unsafe", "socketFactory=unsafe",
            "socketFactoryArg=/tmp", "service=unexpected", "options=-c%20role=unsafe",
            "user=other", "password=synthetic-private", "unknown=value", ""})
    void localUrlAcceptsNoQueryPropertiesIncludingApparentlySafeOnes(String query) {
        var values = local();
        values.put("JOBGUARD_IT_JDBC_URL", PostgresItSettings.LOCAL_URL + "?" + query);
        assertThatThrownBy(() -> PostgresItSettings.evaluate(values, true))
                .isInstanceOf(PostgresItSettings.Refusal.class).hasMessageNotContaining("synthetic-private");
    }

    @ParameterizedTest
    @CsvSource({"JOBGUARD_IT_EXPECTED_HOST,localhost", "JOBGUARD_IT_EXPECTED_HOST,example.invalid",
            "JOBGUARD_IT_EXPECTED_DATABASE,jobguard_it_local_002", "JOBGUARD_IT_EXPECTED_DATABASE,postgres"})
    void declaredIdentityCannotChangeTheFixedLocalTarget(String name, String value) {
        var values = local();
        values.put(name, value);
        assertThatThrownBy(() -> PostgresItSettings.evaluate(values, true))
                .isInstanceOf(PostgresItSettings.Refusal.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "LOCAL-LOOPBACK", "local", "unknown", " local-loopback"})
    void unknownOrBlankTransportFailsClosed(String value) {
        var values = local();
        values.put("JOBGUARD_IT_TRANSPORT", value);
        assertThatThrownBy(() -> PostgresItSettings.evaluate(values, true))
                .isInstanceOf(PostgresItSettings.Refusal.class);
    }

    @Test
    void localModeCannotBeAppliedToCloudTargetAndCaOverrideIsRefused() {
        var cloud = PostgresItSecurityTests.execute();
        cloud.put("JOBGUARD_IT_TRANSPORT", "local-loopback");
        assertThatThrownBy(() -> PostgresItSettings.evaluate(cloud, true))
                .isInstanceOf(PostgresItSettings.Refusal.class);
        var local = local();
        local.put("JOBGUARD_IT_SSL_ROOT_CERT", "synthetic-root.pem");
        assertThatThrownBy(() -> PostgresItSettings.evaluate(local, true))
                .isInstanceOf(PostgresItSettings.Refusal.class).hasMessageContaining("TLS overrides");
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "remote-tls"})
    void remoteRemainsDefaultAndLoopbackDoesNotImplicitlyDisableTls(String transport) {
        var values = local();
        if (transport.equals("absent")) values.remove("JOBGUARD_IT_TRANSPORT");
        else values.put("JOBGUARD_IT_TRANSPORT", transport);
        var settings = PostgresItSettings.evaluate(values, true).settings().orElseThrow();
        assertThat(settings.transport()).isEqualTo(PostgresItSettings.Transport.REMOTE_TLS);
        var properties = PostgresItConnections.driverProperties(settings);
        assertThat(properties.getProperty("sslmode")).isEqualTo("verify-full");
        assertThat(properties.getProperty("sslfactory")).isEqualTo("org.postgresql.ssl.LibPQFactory");
        assertThat(properties.getProperty("sslhostnameverifier"))
                .isEqualTo("org.postgresql.ssl.PGjdbcHostnameVerifier");
        values.put("JOBGUARD_IT_JDBC_URL", PostgresItSettings.LOCAL_URL + "?sslmode=disable");
        assertThatThrownBy(() -> PostgresItSettings.evaluate(values, true))
                .isInstanceOf(PostgresItSettings.Refusal.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"AUTHORIZED", "DISPOSABLE_CONFIRMED", "DB_USERNAME", "DB_PASSWORD", "MODE"})
    void missingLocalExecutionSettingsSkipBeforeConnection(String name) {
        var values = local();
        values.remove("JOBGUARD_IT_" + name);
        var gate = PostgresItSettings.evaluate(values, true);
        assertThat(gate.settings()).isEmpty();
        assertThat(gate.reason()).contains("before connection");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "false", "TRUE", "yes"})
    void localAuthorizationStillRequiresExactAffirmativeConsentForEachMode(String value) {
        var execution = local();
        execution.put("JOBGUARD_IT_AUTHORIZED", value);
        assertThat(PostgresItSettings.evaluate(execution, true).settings()).isEmpty();
        var assessment = localAssessment();
        assessment.put("JOBGUARD_IT_ASSESSMENT_AUTHORIZED", value);
        assertThat(PostgresItSettings.evaluateAssessment(assessment, true).settings()).isEmpty();
        assessment.remove("JOBGUARD_IT_ASSESSMENT_AUTHORIZED");
        assertThat(PostgresItSettings.evaluateAssessment(assessment, true).settings()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void localProfileGatesRemainMutuallyExclusive(boolean execute, boolean assess) {
        assertThat(PostgresItSettings.forProfiles(local(), PostgresItSettings.Mode.EXECUTE,
                execute, assess).settings().isPresent()).isEqualTo(execute && !assess);
        assertThat(PostgresItSettings.forProfiles(localAssessment(), PostgresItSettings.Mode.ASSESS,
                execute, assess).settings().isPresent()).isEqualTo(assess && !execute);
    }

    @Test
    void localAssessmentAndExecutionCannotShareAuthorizationsOrPurpose() {
        assertThat(PostgresItSettings.evaluateAssessment(local(), true).settings()).isEmpty();
        assertThat(PostgresItSettings.evaluate(localAssessment(), true).settings()).isEmpty();
        var assessment = localAssessment();
        assessment.put("JOBGUARD_IT_AUTHORIZED", "true");
        assertThatThrownBy(() -> PostgresItSettings.evaluateAssessment(assessment, true))
                .isInstanceOf(PostgresItSettings.Refusal.class);
        var execution = local();
        execution.put("JOBGUARD_IT_ASSESSMENT_AUTHORIZED", "true");
        assertThatThrownBy(() -> PostgresItSettings.evaluate(execution, true))
                .isInstanceOf(PostgresItSettings.Refusal.class);
    }

    @Test
    void directCallerCannotBypassValidationBeforePoolCreationOrDriverProperties() {
        var original = localSettings();
        try (var pools = mockConstruction(HikariDataSource.class)) {
            for (var invalid : new PostgresItSettings.Settings[] {
                    new PostgresItSettings.Settings("jdbc:postgresql://example.invalid:55432/jobguard_it_local_001",
                            original.username(), original.password(), original.database(), original.host(), null,
                            original.mode(), original.transport()),
                    new PostgresItSettings.Settings(original.url(), original.username(), original.password(),
                            original.database(), original.host(), Path.of("synthetic-root.pem"),
                            original.mode(), original.transport()),
                    new PostgresItSettings.Settings(original.url(), original.username(), original.password(),
                            original.database(), original.host(), null, original.mode(), null)
            }) {
                assertThatThrownBy(() -> PostgresItConnections.open(invalid))
                        .isInstanceOf(PostgresItSettings.Refusal.class);
                assertThatThrownBy(() -> PostgresItConnections.driverProperties(invalid))
                        .isInstanceOf(PostgresItSettings.Refusal.class);
            }
            assertThat(pools.constructed()).isEmpty();
        }
    }

    @Test
    void localReportIsTruthfulRedactedAndDoesNotChangeIsolationBlockers() {
        var settings = PostgresItSettings.evaluateAssessment(localAssessment(), true).settings().orElseThrow();
        var clean = new PostgresItPreflight.Snapshot(settings.database(), settings.username(),
                true, false, false, 0, 0, false, 0, 0, 0, true, true, true);
        var report = PostgresItAssessment.report(clean, settings);
        assertThat(report.blockers()).isEmpty();
        assertThat(report.summary()).contains("transport=local-loopback", "clientTLS=false", "migrationExecuted=false")
                .doesNotContain("verify-full", settings.url(), settings.username(), settings.password());
        assertThat(settings.toString()).doesNotContain(settings.url(), settings.username(), settings.password());
        var unsafe = new PostgresItPreflight.Snapshot(settings.database(), settings.username(),
                false, true, true, 1, 1, false, 1, 1, 1, false, true, true);
        assertThat(PostgresItAssessment.report(unsafe, settings).blockers()).contains(
                PostgresItPreflight.Blocker.OWNERSHIP, PostgresItPreflight.Blocker.ADMINISTRATIVE_ROLE,
                PostgresItPreflight.Blocker.EXISTING_JOBGUARD,
                PostgresItPreflight.Blocker.NONEMPTY_OR_SHARED_DATABASE,
                PostgresItPreflight.Blocker.SCHEMA_CREATE_PRIVILEGE);
    }

    private PostgresItSettings.Settings localSettings() {
        return PostgresItSettings.evaluate(local(), true).settings().orElseThrow();
    }

    private HashMap<String, String> localAssessment() {
        var values = local();
        values.remove("JOBGUARD_IT_AUTHORIZED");
        values.put("JOBGUARD_IT_MODE", "assess");
        values.put("JOBGUARD_IT_ASSESSMENT_AUTHORIZED", "true");
        return values;
    }

    private HashMap<String, String> local() {
        var values = PostgresItSecurityTests.execute();
        values.put("JOBGUARD_IT_TRANSPORT", "local-loopback");
        values.put("JOBGUARD_IT_JDBC_URL", PostgresItSettings.LOCAL_URL);
        values.put("JOBGUARD_IT_EXPECTED_HOST", PostgresItSettings.LOCAL_HOST);
        values.put("JOBGUARD_IT_EXPECTED_DATABASE", PostgresItSettings.LOCAL_DATABASE);
        return values;
    }
}
