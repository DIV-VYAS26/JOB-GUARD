package com.jobguard.job.persistence;

import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobguard.job.JobState;
import com.jobguard.job.RetryPolicy;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.LifecycleMethodExecutionExceptionHandler;
import org.junit.jupiter.api.extension.TestExecutionExceptionHandler;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.opentest4j.TestAbortedException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Real PostgreSQL tests, never selected by ordinary Surefire. No mocked database. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
@ExtendWith(PostgresPersistenceIT.RedactedFailures.class)
@Timeout(60)
class PostgresPersistenceIT {

    private static final Instant SCHEDULE = Instant.parse("2026-12-04T10:00:00Z");
    private static final RetryPolicy POLICY = new RetryPolicy(3, Duration.ofMillis(1750), 2,
            Duration.ofSeconds(5));
    private final String jobType = "it.email." + UUID.randomUUID();
    private final Set<UUID> ownedJobs = ConcurrentHashMap.newKeySet();
    private HikariDataSource pool;
    private NamedParameterJdbcTemplate jdbc;
    private JdbcJobRepository repository;
    private TransactionTemplate transaction;
    private boolean migrated;

    @BeforeAll
    @Timeout(60)
    void authorizedSetupOnly() throws Exception {
        var gate = PostgresItSettings.forProfiles(System.getenv(), PostgresItSettings.Mode.EXECUTE,
                Boolean.getBoolean("jobguard.postgresIt.profileActive"),
                Boolean.getBoolean("jobguard.postgresIt.assessmentProfileActive"));
        assumeTrue(gate.settings().isPresent(), gate.reason());
        var settings = gate.settings().orElseThrow();
        pool = PostgresItConnections.open(settings);
        try {
            try (var connection = pool.getConnection()) {
                connection.setAutoCommit(false);
                try {
                    PostgresItPreflight.verify(connection, settings);
                    ScriptUtils.executeSqlScript(connection,
                            new ClassPathResource("db/migration/V1__create_jobs_and_attempts.sql"));
                    connection.commit();
                    migrated = true;
                } catch (Exception failure) {
                    connection.rollback();
                    throw failure;
                }
            }
            jdbc = new NamedParameterJdbcTemplate(pool);
            var manager = new JobPersistenceConfiguration().jobTransactionManager(pool);
            transaction = new TransactionTemplate(manager);
            transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
            repository = new JdbcJobRepository(jdbc, manager, new ObjectMapper());
        } catch (Exception failure) {
            pool.close();
            throw failure;
        }
    }

    @AfterEach
    @Timeout(30)
    void removeOnlyThisTestsOwnedRows() {
        if (migrated && !ownedJobs.isEmpty()) {
            var parameters = new MapSqlParameterSource("ids", Set.copyOf(ownedJobs)).addValue("job_type", jobType);
            transaction.executeWithoutResult(status -> {
                jdbc.update("""
                        DELETE FROM jobguard.job_attempts a USING jobguard.jobs j
                        WHERE a.job_id = j.id AND j.id IN (:ids) AND j.job_type = :job_type
                        """, parameters);
                jdbc.update("DELETE FROM jobguard.jobs WHERE id IN (:ids) AND job_type = :job_type", parameters);
            });
            ownedJobs.clear();
        }
    }

    @AfterAll
    @Timeout(30)
    void closePoolWithoutDroppingSchema() {
        if (pool != null) {
            pool.close();
        }
    }

    @Test
    void migrationCreatesExpectedTablesAndPartialUniqueIndexes() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_tables WHERE schemaname = 'jobguard'",
                Map.of(), Integer.class)).isEqualTo(2);
        var indexes = jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = 'jobguard'",
                Map.of(), String.class);
        assertThat(indexes).contains("jobs_submission_key_uq", "job_attempts_one_running_uq",
                "jobs_due_idx", "jobs_expired_lease_idx");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM pg_namespace n, LATERAL aclexplode(n.nspacl) a
                WHERE n.nspname = 'jobguard' AND a.grantee = 0
                """, Map.of(), Integer.class)).isZero();
    }

    @Test
    void uuidJsonbTimestampAndRetryPolicyRoundTrip() {
        var input = new JobSubmission(jobType, "{\"b\":2,\"a\":1}", POLICY,
                SCHEDULE.plusNanos(1), "roundtrip");
        var saved = submit(input);
        var read = repository.findById(saved.id()).orElseThrow();
        assertThat(read.id()).isEqualTo(saved.id());
        assertThat(read.status()).isEqualTo(JobState.PENDING);
        assertThat(read.attemptCount()).isZero();
        assertThat(read.retryPolicy()).isEqualTo(POLICY);
        assertThat(read.scheduledAt()).isEqualTo(SCHEDULE.plusNanos(1_000));
        assertThat(read.nextAttemptAt()).isEqualTo(read.scheduledAt());
        assertThat(read.workerId()).isNull();
        assertThat(read.claimToken()).isNull();
        assertThat(read.finishedAt()).isNull();
        assertThat(repository.findByIdempotencyKey(jobType, "roundtrip").orElseThrow().id())
                .isEqualTo(saved.id());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM jobguard.job_attempts WHERE job_id = :id",
                Map.of("id", saved.id()), Integer.class)).isZero();
        assertThat(submit(new JobSubmission(jobType, "{\"a\":1.0,\"b\":2.0}", POLICY,
                SCHEDULE.plusNanos(1_000), "roundtrip")).id()).isEqualTo(saved.id());
    }

    @Test
    void unkeyedJobsAreIndependentAndLookupsCanBeMissing() {
        var first = submit(request(null, "{}", POLICY, null));
        var second = submit(request(null, "{}", POLICY, null));
        assertThat(first.id()).isNotEqualTo(second.id());
        assertThat(repository.findById(UUID.nameUUIDFromBytes("absent".getBytes(java.nio.charset.StandardCharsets.UTF_8))))
                .isEmpty();
        assertThat(repository.findByIdempotencyKey(jobType, "absent")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"payload", "attempts", "initial", "multiplier", "cap", "schedule"})
    void conflictingImmutableInputIsRejected(String difference) {
        var original = submit(request("conflict", "{\"a\":1}", POLICY, SCHEDULE));
        assertThatThrownBy(() -> submit(different("conflict", difference)))
                .isInstanceOf(IdempotencyConflictException.class);
        assertThat(repository.findById(original.id()).orElseThrow().retryPolicy()).isEqualTo(POLICY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"match", "payload", "policy", "schedule"})
    void concurrentWinnerCommitUsesSeparateConnections(String difference) throws Exception {
        String key = "race-commit";
        var executor = Executors.newSingleThreadExecutor();
        try {
            var pending = new java.util.concurrent.atomic.AtomicReference<Future<StoredJob>>();
            var winner = transaction.execute(status -> {
                var job = submit(request(key, "{\"a\":1}", POLICY, SCHEDULE));
                int pid = jdbc.queryForObject("SELECT pg_backend_pid()", Map.of(), Integer.class);
                pending.set(executor.submit(() -> submit(difference.equals("match")
                        ? request(key, "{\"a\":1.0}", POLICY, SCHEDULE)
                        : different(key, difference.equals("policy") ? "attempts" : difference))));
                awaitContenderBlockedBy(pid);
                return job;
            });
            if (difference.equals("match")) {
                assertThat(pending.get().get(20, TimeUnit.SECONDS).id()).isEqualTo(winner.id());
            } else {
                assertThatThrownBy(() -> pending.get().get(20, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(IdempotencyConflictException.class);
            }
            assertThat(jdbc.queryForObject("SELECT count(*) FROM jobguard.jobs WHERE job_type = :type AND idempotency_key = :key",
                    Map.of("type", jobType, "key", key), Integer.class)).isEqualTo(1);
        } finally {
            stop(executor);
        }
    }

    @Test
    void concurrentWinnerRollbackLetsContenderInsertItsOwnJob() throws Exception {
        var executor = Executors.newSingleThreadExecutor();
        try {
            var pending = new java.util.concurrent.atomic.AtomicReference<Future<StoredJob>>();
            var rolledBackId = transaction.execute(status -> {
                var job = submit(request("race-rollback", "{}", POLICY, SCHEDULE));
                int pid = jdbc.queryForObject("SELECT pg_backend_pid()", Map.of(), Integer.class);
                pending.set(executor.submit(() -> submit(request("race-rollback", "{}", POLICY, SCHEDULE))));
                awaitContenderBlockedBy(pid);
                status.setRollbackOnly();
                return job.id();
            });
            var survivor = pending.get().get(20, TimeUnit.SECONDS);
            assertThat(survivor.id()).isNotEqualTo(rolledBackId);
            assertThat(repository.findById(rolledBackId)).isEmpty();
            assertThat(repository.findById(survivor.id())).isPresent();
        } finally {
            stop(executor);
        }
    }

    @Test
    void caughtBusinessConflictPreservesOuterWorkAndRollbackRemovesNewSubmission() {
        submit(request("outer-conflict", "{}", POLICY, SCHEDULE));
        var kept = transaction.execute(status -> {
            var unrelated = submit(request("outer-kept", "{}", POLICY, SCHEDULE));
            assertThatThrownBy(() -> submit(request("outer-conflict", "{\"changed\":true}", POLICY, SCHEDULE)))
                    .isInstanceOf(IdempotencyConflictException.class);
            assertThat(status.isRollbackOnly()).isFalse();
            return unrelated.id();
        });
        assertThat(repository.findById(kept)).isPresent();
        var removed = transaction.execute(status -> {
            var job = submit(request("outer-rolled-back", "{}", POLICY, SCHEDULE));
            status.setRollbackOnly();
            return job.id();
        });
        assertThat(repository.findById(removed)).isEmpty();
    }

    @Test
    void realSqlFailureRollsBackOuterWork() {
        var id = new java.util.concurrent.atomic.AtomicReference<UUID>();
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            id.set(submit(request("sql-error", "{}", POLICY, SCHEDULE)).id());
            assertThatThrownBy(() -> repository.submit(new JobSubmission(jobType, "{\"bad\":\"\\u0000\"}",
                    POLICY, SCHEDULE, null))).isInstanceOf(DataIntegrityViolationException.class);
            assertThat(status.isRollbackOnly()).isTrue();
        })).isInstanceOf(UnexpectedRollbackException.class);
        assertThat(repository.findById(id.get())).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"status", "attempts", "policy", "ownership", "time", "payload"})
    void databaseRejectsInvalidRowsEvenWhenJavaValidationIsBypassed(String invalid) {
        var job = submit(request("constraint", "{}", POLICY, SCHEDULE));
        String assignment = switch (invalid) {
            case "status" -> "status = 'UNKNOWN'";
            case "attempts" -> "attempt_count = max_attempts + 1";
            case "policy" -> "retry_max_delay_ns = 0";
            case "ownership" -> "worker_id = 'unexpected-owner'";
            case "time" -> "next_attempt_at = 'infinity'::timestamptz";
            case "payload" -> "payload = '[]'::jsonb";
            default -> throw new IllegalArgumentException();
        };
        assertThatThrownBy(() -> transaction.executeWithoutResult(status ->
                jdbc.update("UPDATE jobguard.jobs SET " + assignment + " WHERE id = :id", Map.of("id", job.id()))))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(repository.findById(job.id()).orElseThrow().status()).isEqualTo(JobState.PENDING);
    }

    @Test
    void attemptForeignKeyNumberTokenAndRunningUniquenessAreEnforced() {
        var job = submit(request("attempt-constraints", "{}", POLICY, SCHEDULE));
        UUID token = UUID.nameUUIDFromBytes("it-token".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var parameters = new MapSqlParameterSource("job", job.id()).addValue("token", token);
        jdbc.update("""
                UPDATE jobguard.jobs SET status = 'PROCESSING', attempt_count = 1,
                    last_started_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP,
                    next_attempt_at = NULL, worker_id = 'it-worker', claim_token = :token,
                    lease_expires_at = CURRENT_TIMESTAMP + INTERVAL '60 seconds'
                WHERE id = :job
                """, parameters);
        assertThatThrownBy(() -> insertAttempt(job.id(), 0, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
        insertAttempt(job.id(), 1, token);
        assertThatThrownBy(() -> insertAttempt(job.id(), 2, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Finish the first attempt to isolate number uniqueness from the running index.
        jdbc.update("""
                UPDATE jobguard.job_attempts SET outcome = 'SUCCEEDED', completed_at = CURRENT_TIMESTAMP
                WHERE job_id = :job
                """, Map.of("job", job.id()));
        assertThatThrownBy(() -> insertAttempt(job.id(), 1, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
        UUID absent = UUID.randomUUID();
        assertThatThrownBy(() -> insertAttempt(absent, 1, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Use a second job so token reuse is independently tested, not just running-job uniqueness.
        var other = submit(request("attempt-token", "{}", POLICY, SCHEDULE));
        assertThatThrownBy(() -> insertAttempt(other.id(), 1, token))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void insertAttempt(UUID job, int number, UUID token) {
        jdbc.update("""
                INSERT INTO jobguard.job_attempts
                    (id, job_id, attempt_number, claim_token, worker_id, started_at)
                VALUES (:id, :job, :number, :token, 'it-worker', CURRENT_TIMESTAMP)
                """, new MapSqlParameterSource("id", UUID.randomUUID()).addValue("job", job)
                .addValue("number", number).addValue("token", token));
    }

    private StoredJob submit(JobSubmission input) {
        var saved = repository.submit(input);
        ownedJobs.add(saved.id());
        return saved;
    }

    private JobSubmission request(String key, String payload, RetryPolicy policy, Instant schedule) {
        return new JobSubmission(jobType, payload, policy, schedule, key);
    }

    private JobSubmission different(String key, String field) {
        var policy = switch (field) {
            case "attempts" -> new RetryPolicy(4, POLICY.initialDelay(), POLICY.multiplier(), POLICY.maxDelay());
            case "initial" -> new RetryPolicy(3, Duration.ofSeconds(2), 2, POLICY.maxDelay());
            case "multiplier" -> new RetryPolicy(3, POLICY.initialDelay(), 3, POLICY.maxDelay());
            case "cap" -> new RetryPolicy(3, POLICY.initialDelay(), 2, Duration.ofSeconds(6));
            default -> POLICY;
        };
        return request(key, field.equals("payload") ? "{\"a\":2}" : "{\"a\":1}", policy,
                field.equals("schedule") ? SCHEDULE.plusSeconds(1) : SCHEDULE);
    }

    private void awaitContenderBlockedBy(int pid) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            // The winner transaction stays open while polling; discard cached activity snapshots.
            jdbc.getJdbcTemplate().execute("SELECT pg_stat_clear_snapshot()");
            int waiting = jdbc.queryForObject("""
                    SELECT count(*) FROM pg_stat_activity
                    WHERE application_name = 'jobguard-phase2f-execute'
                      AND wait_event_type = 'Lock' AND :pid = ANY(pg_blocking_pids(pid))
                    """, Map.of("pid", pid), Integer.class);
            if (waiting > 0) {
                return;
            }
            java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Contender did not reach an observable PostgreSQL lock wait within the bound");
    }

    private static void stop(ExecutorService executor) throws InterruptedException {
        executor.shutdownNow();
        if (!executor.awaitTermination(20, TimeUnit.SECONDS)) {
            throw new AssertionError("Integration-test executor did not terminate");
        }
    }

    /** Error details are withheld rather than risk printing driver URLs/passwords in Maven reports. */
    public static final class RedactedFailures implements TestExecutionExceptionHandler,
            LifecycleMethodExecutionExceptionHandler {

        @Override
        public void handleTestExecutionException(ExtensionContext context, Throwable failure) throws Throwable {
            redact(failure);
        }

        @Override
        public void handleBeforeAllMethodExecutionException(ExtensionContext context, Throwable failure) throws Throwable {
            redact(failure);
        }

        @Override
        public void handleAfterEachMethodExecutionException(ExtensionContext context, Throwable failure) throws Throwable {
            redact(failure);
        }

        @Override
        public void handleAfterAllMethodExecutionException(ExtensionContext context, Throwable failure) throws Throwable {
            redact(failure);
        }

        private static void redact(Throwable failure) throws Throwable {
            if (failure instanceof TestAbortedException || failure instanceof PostgresItSettings.Refusal) {
                throw failure;
            }
            String state = "unavailable";
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException sql && sql.getSQLState() != null
                        && sql.getSQLState().matches("[A-Z0-9]{5}")) {
                    state = sql.getSQLState();
                    break;
                }
            }
            throw new AssertionError("PostgreSQL IT failure: " + failure.getClass().getSimpleName()
                    + "; SQLSTATE=" + state + "; connection/error details withheld");
        }
    }
}
