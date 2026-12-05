package com.jobguard.job.persistence;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobguard.job.RetryPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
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

/** Real Spring transaction participation over MOCK connections, not PostgreSQL execution. */
class JdbcJobRepositoryTransactionTests {

    private static final Instant TIME = Instant.parse("2026-12-04T10:00:00Z");
    private static final RetryPolicy POLICY = new RetryPolicy(3, Duration.ofSeconds(1), 2,
            Duration.ofSeconds(10));
    private final Connection connection = mock(Connection.class);
    private final DataSource dataSource = mock(DataSource.class);
    private final NamedParameterJdbcOperations jdbc = mock(NamedParameterJdbcOperations.class);
    private final JdbcTransactionManager manager;
    private final JdbcJobRepository repository;
    private final TransactionTemplate outer;
    private final UUID jobId = UUID.randomUUID();
    private final List<String> statements = new ArrayList<>();

    JdbcJobRepositoryTransactionTests() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
        manager = new JobPersistenceConfiguration().jobTransactionManager(dataSource);
        repository = new JdbcJobRepository(jdbc, manager, new ObjectMapper());
        outer = new TransactionTemplate(manager);
        outer.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"payload", "policy", "schedule"})
    void caughtBusinessConflictDoesNotPoisonOuterTransaction(String difference) throws Exception {
        duplicate(!difference.equals("payload"));
        var policy = difference.equals("policy")
                ? new RetryPolicy(4, Duration.ofSeconds(1), 2, Duration.ofSeconds(10)) : POLICY;
        var schedule = difference.equals("schedule") ? TIME.plusSeconds(1) : TIME;

        outer.executeWithoutResult(status -> {
            // Represents the caller's larger unit of work. No physical SQL is executed.
            assertThatThrownBy(() -> repository.submit(request(policy, schedule)))
                    .isInstanceOf(IdempotencyConflictException.class);
            assertThat(status.isRollbackOnly()).isFalse();
        });
        verify(connection).commit();
        verify(connection, never()).rollback();
        assertThat(statements).hasSize(2);
    }

    @Test
    void matchedDuplicateJoinsOuterTransactionAndReturnsExistingIdWithoutEarlyCommit() throws Exception {
        duplicate(true);
        outer.executeWithoutResult(status -> {
            assertThat(repository.submit(request(POLICY, TIME)).id()).isEqualTo(jobId);
            assertThat(status.isRollbackOnly()).isFalse();
            try {
                verify(connection, never()).commit();
            } catch (SQLException failure) {
                throw new AssertionError(failure);
            }
        });
        verify(dataSource).getConnection();
        verify(connection).commit();
        verify(connection, never()).rollback();
        assertThat(statements).hasSize(2);
        assertThat(statements.getFirst()).startsWith("INSERT INTO jobguard.jobs")
                .contains("ON CONFLICT (job_type, idempotency_key) WHERE idempotency_key IS NOT NULL",
                        "DO NOTHING", "RETURNING")
                .doesNotContain("DO UPDATE", "WITH ");
        assertThat(statements.get(1)).startsWith("SELECT ").contains("AS payload_matches");
    }

    @Test
    void actualDataAccessFailureStillMarksOuterTransactionRollbackOnly() {
        doThrow(new DataIntegrityViolationException("simulated unrelated constraint error"))
                .when(jdbc).query(anyString(), any(SqlParameterSource.class),
                        ArgumentMatchers.<RowMapper<Object>>any());
        assertThatThrownBy(() -> outer.executeWithoutResult(status -> {
            assertThatThrownBy(() -> repository.submit(request(POLICY, TIME)))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThat(status.isRollbackOnly()).isTrue();
        })).isInstanceOf(UnexpectedRollbackException.class);
    }

    @Test
    void uncaughtBusinessConflictStillRollsBackAtOuterOwnersBoundary() throws Exception {
        duplicate(false);
        assertThatThrownBy(() -> outer.executeWithoutResult(status -> repository.submit(request(POLICY, TIME))))
                .isInstanceOf(IdempotencyConflictException.class);
        verify(connection).rollback();
        verify(connection, never()).commit();
    }

    @ParameterizedTest
    @ValueSource(ints = {TransactionDefinition.ISOLATION_REPEATABLE_READ,
            TransactionDefinition.ISOLATION_SERIALIZABLE, TransactionDefinition.ISOLATION_DEFAULT})
    void incompatibleOrUnspecifiedOuterIsolationIsRejectedBeforeSubmissionSql(int isolation) {
        outer.setIsolationLevel(isolation);
        outer.executeWithoutResult(status -> {
            assertThatThrownBy(() -> repository.submit(request(POLICY, TIME)))
                    .isInstanceOf(IllegalTransactionStateException.class);
            assertThat(status.isRollbackOnly()).isFalse();
        });
        verifyNoInteractions(jdbc);
    }

    @Test
    void readOnlyOuterTransactionIsRejectedBeforeSubmissionSql() {
        outer.setReadOnly(true);
        outer.executeWithoutResult(status -> {
            assertThatThrownBy(() -> repository.submit(request(POLICY, TIME)))
                    .isInstanceOf(IllegalTransactionStateException.class);
            assertThat(status.isRollbackOnly()).isFalse();
        });
        verifyNoInteractions(jdbc);
    }

    private JobSubmission request(RetryPolicy policy, Instant schedule) {
        return new JobSubmission("email.confirm", "{\"amount\":1}", policy, schedule, "key");
    }

    private void duplicate(boolean payloadMatches) throws SQLException {
        var row = mock(ResultSet.class);
        when(row.getObject("id", UUID.class)).thenReturn(jobId);
        when(row.getString("job_type")).thenReturn("email.confirm");
        when(row.getString("payload_json")).thenReturn("{\"amount\": 1}");
        when(row.getString("status")).thenReturn("PENDING");
        when(row.getInt("max_attempts")).thenReturn(3);
        when(row.getLong("retry_initial_delay_ns")).thenReturn(POLICY.initialDelay().toNanos());
        when(row.getLong("retry_multiplier")).thenReturn(2L);
        when(row.getLong("retry_max_delay_ns")).thenReturn(POLICY.maxDelay().toNanos());
        for (var column : new String[] {"scheduled_at", "next_attempt_at", "created_at", "updated_at"}) {
            when(row.getObject(column, OffsetDateTime.class)).thenReturn(TIME.atOffset(ZoneOffset.UTC));
        }
        when(row.getString("idempotency_key")).thenReturn("key");
        when(row.getBoolean("payload_matches")).thenReturn(payloadMatches);
        doAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            statements.add(sql);
            if (sql.startsWith("INSERT")) {
                return List.of();
            }
            RowMapper<?> mapper = invocation.getArgument(2);
            return List.of(mapper.mapRow(row, 0));
        }).when(jdbc).query(anyString(), any(SqlParameterSource.class), ArgumentMatchers.<RowMapper<Object>>any());
    }
}
