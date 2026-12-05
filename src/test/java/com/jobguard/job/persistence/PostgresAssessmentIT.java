package com.jobguard.job.persistence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Separate opt-in assessment entry point. Does not load V1 or instantiate a repository. */
@ExtendWith(PostgresPersistenceIT.RedactedFailures.class)
class PostgresAssessmentIT {
    @Test
    @Timeout(60)
    void assessApprovedDisposableTargetReadOnly() throws Exception {
        var gate = PostgresItSettings.forProfiles(System.getenv(), PostgresItSettings.Mode.ASSESS,
                Boolean.getBoolean("jobguard.postgresIt.profileActive"),
                Boolean.getBoolean("jobguard.postgresIt.assessmentProfileActive"));
        assumeTrue(gate.settings().isPresent(), gate.reason());
        var settings = gate.settings().orElseThrow();
        try (var pool = PostgresItConnections.open(settings); var connection = pool.getConnection()) {
            var report = PostgresItAssessment.run(connection, settings);
            System.out.println(report.summary());
            if (!report.blockers().isEmpty()) {
                throw new PostgresItSettings.Refusal("Read-only assessment found migration blockers: " + report.blockers());
            }
        }
    }
}
