package com.jobguard.job.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.jobguard.job.JobState;
import com.jobguard.job.RetryPolicy;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Submission/read foundation only. No claiming, attempt writes, or execution. */
public final class JdbcJobRepository {

    private static final String COLUMNS = """
            id, job_type, payload::text AS payload_json, status, attempt_count,
            max_attempts, retry_initial_delay_ns, retry_multiplier, retry_max_delay_ns,
            scheduled_at, next_attempt_at, created_at, updated_at, last_started_at,
            finished_at, worker_id, claim_token, lease_expires_at, idempotency_key
            """;
    private static final String INSERT = """
            INSERT INTO jobguard.jobs
                (id, job_type, payload, status, attempt_count, max_attempts,
                 retry_initial_delay_ns, retry_multiplier, retry_max_delay_ns,
                 scheduled_at, next_attempt_at, idempotency_key)
            VALUES (:id, :job_type, CAST(:payload AS jsonb), 'PENDING', 0, :max_attempts,
                    :initial_delay_ns, :multiplier, :max_delay_ns,
                    COALESCE(:scheduled_at, CURRENT_TIMESTAMP),
                    COALESCE(:scheduled_at, CURRENT_TIMESTAMP), :idempotency_key)
            ON CONFLICT (job_type, idempotency_key) WHERE idempotency_key IS NOT NULL
            DO NOTHING
            RETURNING
            """ + COLUMNS;
    private static final String SELECT = "SELECT " + COLUMNS + " FROM jobguard.jobs ";
    private static final String KEY_PREDICATE =
            "WHERE job_type = :job_type AND idempotency_key = :idempotency_key";
    private static final String DUPLICATE = "SELECT " + COLUMNS
            + ", payload = CAST(:payload AS jsonb) AS payload_matches FROM jobguard.jobs "
            + KEY_PREDICATE;

    private final NamedParameterJdbcOperations jdbc;
    private final TransactionTemplate submissionTransaction;
    private final ObjectReader payloadReader;

    public JdbcJobRepository(NamedParameterJdbcOperations jdbc,
                             PlatformTransactionManager transactionManager, ObjectMapper mapper) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
        this.submissionTransaction = new TransactionTemplate(
                Objects.requireNonNull(transactionManager, "transactionManager must not be null"));
        this.submissionTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.submissionTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        this.payloadReader = Objects.requireNonNull(mapper, "mapper must not be null")
                .readerFor(JsonNode.class)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    public StoredJob submit(JobSubmission submission) {
        Objects.requireNonNull(submission, "submission must not be null");
        validatePayload(submission.payloadJson());
        var parameters = parameters(submission).addValue("id", UUID.randomUUID());
        var outcome = Objects.requireNonNull(submissionTransaction.execute(transaction -> {
            var inserted = DataAccessUtils.singleResult(jdbc.query(INSERT, parameters, this::mapJob));
            if (inserted != null) {
                return new SubmissionOutcome(inserted, false);
            }
            if (submission.idempotencyKey() == null) {
                throw new DataRetrievalFailureException("Submission returned no row without a deduplication key");
            }
            // Separate statement: READ COMMITTED sees the concurrent winner after ON CONFLICT waits.
            var existing = DataAccessUtils.singleResult(jdbc.query(DUPLICATE, parameters,
                    (rs, row) -> new Existing(mapJob(rs, row), rs.getBoolean("payload_matches"))));
            if (existing == null) {
                throw new DataRetrievalFailureException("Conflicting submission is unavailable; retry submission");
            }
            boolean conflict = !existing.payloadMatches()
                    || !existing.job().retryPolicy().equals(submission.retryPolicy())
                    || (submission.scheduledAt() != null
                    && !submission.scheduledAt().equals(existing.job().scheduledAt()));
            return new SubmissionOutcome(existing.job(), conflict);
        }));
        // An expected business mismatch must not mark a participating outer transaction
        // rollback-only. SQL/infrastructure failures still escape the callback and roll back.
        // The outer transaction owner can catch this exception or let it roll back its unit of work.
        if (outcome.conflict()) {
            throw new IdempotencyConflictException();
        }
        return outcome.job();
    }

    public Optional<StoredJob> findById(UUID id) {
        Objects.requireNonNull(id, "id must not be null");
        return Optional.ofNullable(DataAccessUtils.singleResult(jdbc.query(SELECT + "WHERE id = :id",
                new MapSqlParameterSource("id", id), this::mapJob)));
    }

    public Optional<StoredJob> findByIdempotencyKey(String jobType, String key) {
        JobSubmission.validateJobType(jobType);
        JobSubmission.validateKey(key);
        return Optional.ofNullable(DataAccessUtils.singleResult(jdbc.query(SELECT + KEY_PREDICATE,
                new MapSqlParameterSource("job_type", jobType).addValue("idempotency_key", key), this::mapJob)));
    }

    private MapSqlParameterSource parameters(JobSubmission submission) {
        var policy = submission.retryPolicy();
        return new MapSqlParameterSource("job_type", submission.jobType())
                .addValue("payload", submission.payloadJson())
                .addValue("max_attempts", policy.maxAttempts())
                .addValue("initial_delay_ns", policy.initialDelay().toNanos())
                .addValue("multiplier", policy.multiplier())
                .addValue("max_delay_ns", policy.maxDelay().toNanos())
                .addValue("scheduled_at", submission.scheduledAt() == null ? null
                        : submission.scheduledAt().atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("idempotency_key", submission.idempotencyKey(), Types.VARCHAR);
    }

    private void validatePayload(String payload) {
        try {
            JsonNode value = payloadReader.readValue(payload);
            if (value == null || !value.isObject()) {
                throw new IllegalArgumentException("payload must be one JSON object");
            }
        } catch (JsonProcessingException invalidJson) {
            // Do not include parser messages/causes that may contain the submitted payload.
            throw new IllegalArgumentException("payload must be one valid JSON object");
        }
    }

    private StoredJob mapJob(ResultSet rs, int row) throws SQLException {
        return new StoredJob(rs.getObject("id", UUID.class), rs.getString("job_type"),
                rs.getString("payload_json"), JobState.valueOf(rs.getString("status")),
                rs.getInt("attempt_count"),
                new RetryPolicy(rs.getInt("max_attempts"), Duration.ofNanos(rs.getLong("retry_initial_delay_ns")),
                        rs.getLong("retry_multiplier"), Duration.ofNanos(rs.getLong("retry_max_delay_ns"))),
                instant(rs, "scheduled_at"), instant(rs, "next_attempt_at"), instant(rs, "created_at"),
                instant(rs, "updated_at"), instant(rs, "last_started_at"), instant(rs, "finished_at"),
                rs.getString("worker_id"), rs.getObject("claim_token", UUID.class),
                instant(rs, "lease_expires_at"), rs.getString("idempotency_key"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private record SubmissionOutcome(StoredJob job, boolean conflict) {
    }

    private record Existing(StoredJob job, boolean payloadMatches) {
    }
}
