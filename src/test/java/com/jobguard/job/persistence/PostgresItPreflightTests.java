package com.jobguard.job.persistence;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Pure snapshot validation only; no database metadata query is executed here. */
class PostgresItPreflightTests {

    private final PostgresItSettings.Settings settings = new PostgresItSettings.Settings(
            "redacted-synthetic-url", "synthetic-user", "synthetic-placeholder",
            "jobguard_it_synthetic", "example.invalid", null);

    @Test
    void acceptsOnlyTheApprovedEmptyOwnedTlsDatabase() {
        assertThatCode(() -> PostgresItPreflight.validate(snapshot(true, false, false, 0, 0, true), settings))
                .doesNotThrowAnyException();
    }

    @Test
    void refusesExistingSchemaRatherThanDroppingOrReusingIt() {
        assertThatThrownBy(() -> PostgresItPreflight.validate(snapshot(true, false, true, 0, 0, true), settings))
                .isInstanceOf(PostgresItSettings.Refusal.class).hasMessageContaining("EXISTING_JOBGUARD");
    }

    @Test
    void refusesUnownedSuperuserSharedOrMismatchedTargets() {
        for (var candidate : new PostgresItPreflight.Snapshot[] {
                snapshot(false, false, false, 0, 0, true),
                snapshot(true, true, false, 0, 0, true),
                snapshot(true, false, false, 1, 0, true),
                snapshot(true, false, false, 0, 1, true),
                new PostgresItPreflight.Snapshot("other", "synthetic-user", true, false, false, 0, 0, true, 0, 0),
                new PostgresItPreflight.Snapshot(settings.database(), "other", true, false, false, 0, 0, true, 0, 0)
        }) {
            assertThatThrownBy(() -> PostgresItPreflight.validate(candidate, settings))
                    .isInstanceOf(PostgresItSettings.Refusal.class);
        }
    }

    @Test
    void refusesOtherClientsAndLargeObjectData() {
        for (var candidate : new PostgresItPreflight.Snapshot[] {
                new PostgresItPreflight.Snapshot(settings.database(), settings.username(),
                        true, false, false, 0, 0, true, 1, 0),
                new PostgresItPreflight.Snapshot(settings.database(), settings.username(),
                        true, false, false, 0, 0, true, 0, 1)
        }) {
            assertThatThrownBy(() -> PostgresItPreflight.validate(candidate, settings))
                    .isInstanceOf(PostgresItSettings.Refusal.class);
        }
    }

    @Test
    void proxyBackendTlsFalseOrUnknownDoesNotOverrideEnforcedClientTlsPolicy() {
        assertThatCode(() -> PostgresItPreflight.validate(snapshot(true, false, false, 0, 0, false), settings))
                .doesNotThrowAnyException();
        assertThatCode(() -> PostgresItPreflight.validate(new PostgresItPreflight.Snapshot(
                settings.database(), settings.username(), true, false, false, 0, 0, null, 0, 0), settings))
                .doesNotThrowAnyException();
    }

    @Test
    void unsafeReachableRoleOrMissingCreatePrivilegeBlocksMigration() {
        for (var candidate : new PostgresItPreflight.Snapshot[] {
                new PostgresItPreflight.Snapshot(settings.database(), settings.username(), true,
                        false, false, 0, 0, false, 0, 0, 1, true, true, false),
                new PostgresItPreflight.Snapshot(settings.database(), settings.username(), true,
                        false, false, 0, 0, false, 0, 0, 0, false, true, false),
                new PostgresItPreflight.Snapshot(settings.database(), settings.username(), true,
                        false, false, 0, 0, false, 0, 0, 0, true, false, false)
        }) {
            assertThatThrownBy(() -> PostgresItPreflight.validate(candidate, settings))
                    .isInstanceOf(PostgresItSettings.Refusal.class);
        }
    }

    private PostgresItPreflight.Snapshot snapshot(boolean owner, boolean superuser, boolean schema,
                                                 long otherSchemas, long objects, boolean tls) {
        return new PostgresItPreflight.Snapshot(settings.database(), settings.username(), owner,
                superuser, schema, otherSchemas, objects, tls, 0, 0);
    }
}
