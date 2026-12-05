package com.jobguard.job.persistence;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Synthetic reserved-domain settings only; these tests cannot open connections. */
class PostgresItSettingsTests {

    @Test
    void inactiveProfileAndMissingSettingsSkipBeforeAnyDatabaseSetup() {
        assertThat(PostgresItSettings.evaluate(settings(), false).settings()).isEmpty();
        var gate = PostgresItSettings.evaluate(Map.of(), true);
        assertThat(gate.settings()).isEmpty();
        assertThat(gate.reason()).contains("before connection", "JOBGUARD_IT_JDBC_URL", "JOBGUARD_IT_AUTHORIZED");
    }

    @Test
    void everyRequiredSettingIsMandatory() {
        for (var name : PostgresItSettings.REQUIRED) {
            var values = settings();
            values.remove(PostgresItSettings.PREFIX + name);
            assertThat(PostgresItSettings.evaluate(values, true).settings()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"false", "TRUE", "yes"})
    void nonAffirmativeAuthorizationSkips(String authorization) {
        var values = settings();
        values.put("JOBGUARD_IT_AUTHORIZED", authorization);
        assertThat(PostgresItSettings.evaluate(values, true).settings()).isEmpty();
    }

    @Test
    void disposableAcknowledgmentCannotBeOmittedOrReplacedByAuthorization() {
        var values = settings();
        values.put("JOBGUARD_IT_DISPOSABLE_CONFIRMED", "false");
        assertThat(PostgresItSettings.evaluate(values, true).settings()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "jdbc:postgresql://example.invalid/jobguard_it_synthetic?sslmode=disable",
            "jdbc:postgresql://example.invalid/jobguard_it_synthetic?sslmode=require",
            "jdbc:postgresql://example.invalid/jobguard_it_synthetic?sslmode=verify-full&sslmode=disable",
            "jdbc:postgresql://example.invalid/jobguard_it_synthetic?sslmode=verify-full&sslfactory=unsafe",
            "jdbc:postgresql://someone:private@example.invalid/jobguard_it_synthetic",
            "jdbc:postgresql://example.invalid/postgres",
            "jdbc:postgresql://other.invalid/jobguard_it_synthetic",
            "jdbc:postgresql://example.invalid/jobguard_it_synthetic#fragment",
            "jdbc:postgresql:jobguard_it_synthetic",
            "jdbc:postgresql://example.invalid,other.invalid/jobguard_it_synthetic"
    })
    void rejectsUnsafeOrUnapprovedUrlsWithoutEchoingThem(String url) {
        var values = settings();
        values.put("JOBGUARD_IT_JDBC_URL", url);
        assertThatThrownBy(() -> PostgresItSettings.evaluate(values, true))
                .isInstanceOf(PostgresItSettings.Refusal.class).hasMessageNotContaining(url);
    }

    @Test
    void validSettingsAreRedactedAndRequireNoCertificateOverride() {
        var gate = PostgresItSettings.evaluate(settings(), true);
        var valid = gate.settings().orElseThrow();
        assertThat(valid.rootCertificate()).isNull();
        assertThat(valid.toString()).doesNotContain(valid.url(), valid.username(), valid.password());
    }

    @Test
    void noTlsParameterStillUsesTheSameValidatedTarget() {
        var values = settings();
        values.put("JOBGUARD_IT_JDBC_URL", "jdbc:postgresql://example.invalid/jobguard_it_synthetic");
        assertThat(PostgresItSettings.evaluate(values, true).settings()).isPresent();
    }

    @Test
    void genericDatabaseNamesAndUnreadableTrustOverridesAreRejected() {
        var values = settings();
        values.put("JOBGUARD_IT_EXPECTED_DATABASE", "postgres");
        var invalidDatabase = values;
        assertThatThrownBy(() -> PostgresItSettings.evaluate(invalidDatabase, true))
                .isInstanceOf(PostgresItSettings.Refusal.class);
        values = settings();
        values.put("JOBGUARD_IT_SSL_ROOT_CERT", "missing-it-certificate.pem");
        var invalidCertificate = values;
        assertThatThrownBy(() -> PostgresItSettings.evaluate(invalidCertificate, true))
                .isInstanceOf(PostgresItSettings.Refusal.class);
    }

    private HashMap<String, String> settings() {
        // Deliberately fictitious inputs, never read from the actual environment.
        return new HashMap<>(Map.of(
                "JOBGUARD_IT_JDBC_URL", "jdbc:postgresql://example.invalid/jobguard_it_synthetic?sslmode=verify-full",
                "JOBGUARD_IT_DB_USERNAME", "synthetic-user",
                "JOBGUARD_IT_DB_PASSWORD", "synthetic-placeholder",
                "JOBGUARD_IT_AUTHORIZED", "true",
                "JOBGUARD_IT_DISPOSABLE_CONFIRMED", "true",
                "JOBGUARD_IT_EXPECTED_DATABASE", "jobguard_it_synthetic",
                "JOBGUARD_IT_EXPECTED_HOST", "example.invalid",
                "JOBGUARD_IT_MODE", "execute"));
    }
}
