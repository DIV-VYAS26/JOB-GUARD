package com.jobguard.job.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobguard.job.JobState;
import com.jobguard.job.RetryPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.TransactionSystemException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Exercises Java mapping and transaction callbacks, NOT PostgreSQL behavior. */
class JdbcJobRepositoryTests {

    private static final Instant TIME = Instant.parse("2026-12-04T10:00:00Z");
    private static final RetryPolicy POLICY = new RetryPolicy(3, Duration.ofSeconds(1), 2,
            Duration.ofSeconds(10));
    private final NamedParameterJdbcOperations jdbc = mock(NamedParameterJdbcOperations.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final TransactionStatus transaction = mock(TransactionStatus.class);
    private final List<String> statements = new ArrayList<>();
    private final List<SqlParameterSource> parameters = new ArrayList<>();
    private final JdbcJobRepository repository;

    JdbcJobRepositoryTests() {
        when(manager.getTransaction(any())).thenReturn(transaction);
        repository = new JdbcJobRepository(jdbc, manager, new ObjectMapper());
    }

    @Test
    void newSubmissionBindsInputAndCreatesPendingJobWithoutStartingAttempt() throws Exception {
        var id = UUID.randomUUID();
        queryRows(List.of(row(id, JobState.PENDING)));
        String payload = "{\"name\":\"O'Reilly\"}";
        var saved = repository.submit(new JobSubmission("email.confirm", payload, POLICY, TIME, "key"));

        assertThat(saved.id()).isEqualTo(id);
        assertThat(saved.status()).isEqualTo(JobState.PENDING);
        assertThat(saved.attemptCount()).isZero();
        assertThat(saved.retryPolicy()).isEqualTo(POLICY);
        assertThat(saved.nextAttemptAt()).isEqualTo(TIME);
        assertThat(saved.claimToken()).isNull();
        assertThat(saved.lastStartedAt()).isNull();
        assertThat(statements).hasSize(1);
        assertThat(statements.getFirst()).contains("'PENDING', 0", "CAST(:payload AS jsonb)", "DO NOTHING")
                .doesNotContain(payload, "job_attempts", "DO UPDATE");
        var bound = parameters.getFirst();
        assertThat(bound.getValue("payload")).isEqualTo(payload);
        assertThat(bound.getValue("id")).isInstanceOf(UUID.class);
        assertThat(bound.getValue("job_type")).isEqualTo("email.confirm");
        assertThat(bound.getValue("idempotency_key")).isEqualTo("key");
        assertThat(bound.getValue("max_attempts")).isEqualTo(3);
        assertThat(bound.getValue("initial_delay_ns")).isEqualTo(1_000_000_000L);
        assertThat(bound.getValue("multiplier")).isEqualTo(2L);
        assertThat(bound.getValue("max_delay_ns")).isEqualTo(10_000_000_000L);
        assertThat(bound.getValue("scheduled_at")).isEqualTo(TIME.atOffset(ZoneOffset.UTC));
        var definition = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(manager).getTransaction(definition.capture());
        assertThat(definition.getValue().getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
        assertThat(definition.getValue().getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRED);
        verify(manager).commit(transaction);
    }

    @ParameterizedTest
    @EnumSource(JobState.class)
    void readsEveryStateAndMapsPolicyTimesAndNullableOwnership(JobState state) throws Exception {
        var id = UUID.randomUUID();
        var rs = row(id, state);
        UUID token = UUID.randomUUID();
        if (state == JobState.PROCESSING) {
            when(rs.getString("worker_id")).thenReturn("worker-1");
            when(rs.getObject("claim_token", UUID.class)).thenReturn(token);
            when(rs.getObject("lease_expires_at", OffsetDateTime.class))
                    .thenReturn(TIME.plusSeconds(60).atOffset(ZoneOffset.UTC));
        }
        queryRows(List.of(rs));
        var saved = repository.findById(id).orElseThrow();
        assertThat(saved.status()).isEqualTo(state);
        assertThat(saved.jobType()).isEqualTo("email.confirm");
        assertThat(saved.payloadJson()).isEqualTo("{\"amount\": 1}");
        assertThat(saved.retryPolicy()).isEqualTo(POLICY);
        assertThat(saved.createdAt()).isEqualTo(TIME);
        assertThat(saved.updatedAt()).isEqualTo(TIME);
        assertThat(saved.scheduledAt()).isEqualTo(TIME);
        assertThat(saved.idempotencyKey()).isEqualTo("key");
        assertThat(saved.attemptCount()).isEqualTo(state == JobState.PENDING ? 0 : 1);
        assertThat(saved.lastStartedAt()).isEqualTo(state == JobState.PENDING ? null : TIME);
        assertThat(saved.finishedAt()).isEqualTo(state.isTerminal() ? TIME : null);
        assertThat(saved.nextAttemptAt()).isEqualTo(
                state == JobState.PENDING || state == JobState.RETRY_WAIT ? TIME : null);
        assertThat(saved.claimToken()).isEqualTo(state == JobState.PROCESSING ? token : null);
        assertThat(saved.workerId()).isEqualTo(state == JobState.PROCESSING ? "worker-1" : null);
        assertThat(saved.leaseExpiresAt()).isEqualTo(state == JobState.PROCESSING ? TIME.plusSeconds(60) : null);
        assertThat(parameters.getFirst().getValue("id")).isEqualTo(id);
        verifyNoInteractions(manager);
    }

    @Test
    void missingIdAndKeyReturnEmpty() throws Exception {
        queryRows(List.of(), List.of());
        assertThat(repository.findById(UUID.randomUUID())).isEmpty();
        assertThat(repository.findByIdempotencyKey("email.confirm", "missing")).isEmpty();
    }

    @Test
    void lookupKeyIncludesJobTypeAndBindsPotentialSqlCharacters() throws Exception {
        var id = UUID.randomUUID();
        queryRows(List.of(row(id, JobState.PENDING)));
        String key = "key' OR '1'='1";
        assertThat(repository.findByIdempotencyKey("email.confirm", key).orElseThrow().id()).isEqualTo(id);
        assertThat(statements.getFirst()).contains("job_type = :job_type", "idempotency_key = :idempotency_key")
                .doesNotContain(key);
        assertThat(parameters.getFirst().getValue("idempotency_key")).isEqualTo(key);
    }

    @Test
    void matchingDuplicateUsesDatabaseJsonbEqualityAndReturnsTerminalJobUnchanged() throws Exception {
        var existingId = UUID.randomUUID();
        var existing = row(existingId, JobState.COMPLETED);
        when(existing.getBoolean("payload_matches")).thenReturn(true);
        queryRows(List.of(), List.of(existing));
        var saved = repository.submit(new JobSubmission("email.confirm", "{\"amount\":1.0}", POLICY, null, "key"));
        assertThat(saved.id()).isEqualTo(existingId);
        assertThat(saved.status()).isEqualTo(JobState.COMPLETED);
        assertThat(statements).hasSize(2);
        assertThat(statements.get(1)).contains("payload = CAST(:payload AS jsonb) AS payload_matches");
        assertThat(parameters.getFirst().getValue("scheduled_at")).isNull();
        verify(manager).commit(transaction);
    }

    @Test
    void differentPayloadConflictsWithoutRequestingRollback() throws Exception {
        queryRows(List.of(), List.of(row(UUID.randomUUID(), JobState.PENDING)));
        assertThatThrownBy(() -> repository.submit(submission(POLICY, TIME)))
                .isInstanceOf(IdempotencyConflictException.class)
                .hasMessage("Idempotency key is already associated with a different submission")
                .hasMessageNotContaining("{");
        verify(manager).commit(transaction);
        verify(manager, never()).rollback(transaction);
    }

    @ParameterizedTest
    @CsvSource({"4, 1, 2, 10", "3, 2, 2, 10", "3, 1, 3, 10", "3, 1, 2, 11"})
    void everyRetryPolicyFieldParticipatesInConflict(int max, long initial, long multiplier, long cap) throws Exception {
        var existing = row(UUID.randomUUID(), JobState.PENDING);
        when(existing.getBoolean("payload_matches")).thenReturn(true);
        queryRows(List.of(), List.of(existing));
        var different = new RetryPolicy(max, Duration.ofSeconds(initial), multiplier, Duration.ofSeconds(cap));
        assertThatThrownBy(() -> repository.submit(submission(different, TIME)))
                .isInstanceOf(IdempotencyConflictException.class);
        verify(manager).commit(transaction);
        verify(manager, never()).rollback(transaction);
    }

    @Test
    void differentExplicitScheduleConflicts() throws Exception {
        var existing = row(UUID.randomUUID(), JobState.PENDING);
        when(existing.getBoolean("payload_matches")).thenReturn(true);
        queryRows(List.of(), List.of(existing));
        assertThatThrownBy(() -> repository.submit(submission(POLICY, TIME.plusSeconds(1))))
                .isInstanceOf(IdempotencyConflictException.class);
        verify(manager).commit(transaction);
        verify(manager, never()).rollback(transaction);
    }

    @Test
    void explicitScheduleIsComparedAtThePersistedMicrosecondPrecision() throws Exception {
        var existing = row(UUID.randomUUID(), JobState.PENDING);
        when(existing.getObject("scheduled_at", OffsetDateTime.class))
                .thenReturn(TIME.plusNanos(1_000).atOffset(ZoneOffset.UTC));
        when(existing.getBoolean("payload_matches")).thenReturn(true);
        queryRows(List.of(), List.of(existing));
        assertThat(repository.submit(submission(POLICY, TIME.plusNanos(1))).scheduledAt())
                .isEqualTo(TIME.plusNanos(1_000));
    }

    @Test
    void unkeyedSubmissionsDoNotUseDuplicateLookupAndHaveIndependentIds() throws Exception {
        var id1 = UUID.randomUUID();
        var id2 = UUID.randomUUID();
        queryRows(List.of(row(id1, JobState.PENDING)), List.of(row(id2, JobState.PENDING)));
        var request = new JobSubmission("email.confirm", "{}", POLICY, null, null);
        assertThat(repository.submit(request).id()).isEqualTo(id1);
        assertThat(repository.submit(request).id()).isEqualTo(id2);
        assertThat(parameters.get(0).getValue("id")).isNotEqualTo(parameters.get(1).getValue("id"));
        assertThat(statements).allMatch(sql -> sql.startsWith("INSERT"));
    }

    @Test
    void vanishedConflictingRowFailsInsteadOfReportingSuccess() throws Exception {
        queryRows(List.of(), List.of());
        assertThatThrownBy(() -> repository.submit(submission(POLICY, null)))
                .isInstanceOf(DataRetrievalFailureException.class);
        verify(manager).rollback(transaction);
    }

    @Test
    void missingReturningRowWithoutKeyFailsAndRollsBack() throws Exception {
        queryRows(List.of());
        assertThatThrownBy(() -> repository.submit(new JobSubmission("email.confirm", "{}", POLICY, null, null)))
                .isInstanceOf(DataRetrievalFailureException.class);
        assertThat(statements).hasSize(1);
        verify(manager).rollback(transaction);
    }

    @Test
    void databaseWriteFailurePropagatesAndRequestsRollback() {
        doThrow(new DataIntegrityViolationException("simulated failure")).when(jdbc)
                .query(anyString(), any(SqlParameterSource.class), ArgumentMatchers.<RowMapper<Object>>any());
        assertThatThrownBy(() -> repository.submit(submission(POLICY, TIME)))
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(manager).rollback(transaction);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "null", "[]", "1", "{} {}", "{\"a\":1,\"a\":2}"})
    void invalidJsonNeverStartsTransaction(String json) {
        assertThatIllegalArgumentException().isThrownBy(() -> repository.submit(
                new JobSubmission("email.confirm", json, POLICY, null, null)))
                .withMessageNotContaining(json.isEmpty() ? "sentinel" : json);
        verifyNoInteractions(jdbc, manager);
    }

    @Test
    void rejectsNullSubmissionIdAndInvalidLookupKeyBeforeDatabaseAccess() {
        assertThatNullPointerException().isThrownBy(() -> repository.submit(null));
        assertThatNullPointerException().isThrownBy(() -> repository.findById(null));
        assertThatIllegalArgumentException().isThrownBy(() -> repository.findByIdempotencyKey("bad type", "key"));
        assertThatIllegalArgumentException().isThrownBy(() -> repository.findByIdempotencyKey("email.confirm", null));
        verifyNoInteractions(jdbc, manager);
    }

    @Test
    void commitFailureIsNotReportedAsSuccessfulSubmission() throws Exception {
        queryRows(List.of(row(UUID.randomUUID(), JobState.PENDING)));
        doThrow(new TransactionSystemException("simulated commit failure")).when(manager).commit(transaction);
        assertThatThrownBy(() -> repository.submit(submission(POLICY, TIME)))
                .isInstanceOf(TransactionSystemException.class);
        // A real manager owns commit-error cleanup; the caller must reconcile ambiguous outcomes.
        verify(manager).commit(transaction);
    }

    @Test
    void mappingPreservesNanosecondPolicyAndConvertsOffsetTimestampToInstant() throws Exception {
        var rs = row(UUID.randomUUID(), JobState.PENDING);
        when(rs.getLong("retry_initial_delay_ns")).thenReturn(1L);
        when(rs.getLong("retry_max_delay_ns")).thenReturn(Duration.ofDays(90).toNanos());
        when(rs.getObject("scheduled_at", OffsetDateTime.class))
                .thenReturn(TIME.atOffset(ZoneOffset.ofHoursMinutes(5, 30)));
        queryRows(List.of(rs));
        var saved = repository.findById(UUID.randomUUID()).orElseThrow();
        assertThat(saved.scheduledAt()).isEqualTo(TIME);
        assertThat(saved.retryPolicy().initialDelay()).isEqualTo(Duration.ofNanos(1));
        assertThat(saved.retryPolicy().maxDelay()).isEqualTo(Duration.ofDays(90));
        assertThat(saved.toString()).doesNotContain("amount", "key=", "claimToken=");
    }

    private JobSubmission submission(RetryPolicy policy, Instant schedule) {
        return new JobSubmission("email.confirm", "{\"amount\":1}", policy, schedule, "key");
    }

    @SafeVarargs
    private final void queryRows(List<ResultSet>... responses) throws SQLException {
        var iterator = Arrays.asList(responses).iterator();
        doAnswer(invocation -> {
            statements.add(invocation.getArgument(0));
            parameters.add(invocation.getArgument(1));
            RowMapper<?> mapper = invocation.getArgument(2);
            var result = new ArrayList<>();
            int index = 0;
            for (var rs : iterator.next()) {
                result.add(mapper.mapRow(rs, index++));
            }
            return result;
        }).when(jdbc).query(anyString(), any(SqlParameterSource.class), ArgumentMatchers.<RowMapper<Object>>any());
    }

    private ResultSet row(UUID id, JobState state) throws SQLException {
        var rs = mock(ResultSet.class);
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getString("job_type")).thenReturn("email.confirm");
        when(rs.getString("payload_json")).thenReturn("{\"amount\": 1}");
        when(rs.getString("status")).thenReturn(state.name());
        when(rs.getInt("attempt_count")).thenReturn(state == JobState.PENDING ? 0 : 1);
        when(rs.getInt("max_attempts")).thenReturn(POLICY.maxAttempts());
        when(rs.getLong("retry_initial_delay_ns")).thenReturn(POLICY.initialDelay().toNanos());
        when(rs.getLong("retry_multiplier")).thenReturn(POLICY.multiplier());
        when(rs.getLong("retry_max_delay_ns")).thenReturn(POLICY.maxDelay().toNanos());
        for (var column : new String[] {"scheduled_at", "created_at", "updated_at"}) {
            when(rs.getObject(column, OffsetDateTime.class)).thenReturn(TIME.atOffset(ZoneOffset.UTC));
        }
        if (state == JobState.PENDING || state == JobState.RETRY_WAIT) {
            when(rs.getObject("next_attempt_at", OffsetDateTime.class)).thenReturn(TIME.atOffset(ZoneOffset.UTC));
        }
        if (state != JobState.PENDING) {
            when(rs.getObject("last_started_at", OffsetDateTime.class)).thenReturn(TIME.atOffset(ZoneOffset.UTC));
        }
        if (state.isTerminal()) {
            when(rs.getObject("finished_at", OffsetDateTime.class)).thenReturn(TIME.atOffset(ZoneOffset.UTC));
        }
        when(rs.getString("idempotency_key")).thenReturn("key");
        return rs;
    }
}
