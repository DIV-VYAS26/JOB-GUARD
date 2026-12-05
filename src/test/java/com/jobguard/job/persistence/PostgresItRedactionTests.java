package com.jobguard.job.persistence;

import java.sql.SQLException;

import org.junit.jupiter.api.Test;
import org.opentest4j.TestAbortedException;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/** Exercises exception sanitization only; never constructs the integration fixture or a pool. */
class PostgresItRedactionTests {

    @Test
    void sanitizesTestAndLifecycleFailuresIncludingNestedAndSuppressedDetails() {
        var handlers = new PostgresPersistenceIT.RedactedFailures();
        var sql = new SQLException("synthetic connection/credential details", "08001");
        sql.addSuppressed(new IllegalStateException("synthetic suppressed details"));
        var failure = new DataAccessResourceFailureException("synthetic outer details", sql);
        Throwable[] sanitized = {
                catchThrowable(() -> handlers.handleTestExecutionException(null, failure)),
                catchThrowable(() -> handlers.handleBeforeAllMethodExecutionException(null, failure)),
                catchThrowable(() -> handlers.handleAfterEachMethodExecutionException(null, failure)),
                catchThrowable(() -> handlers.handleAfterAllMethodExecutionException(null, failure))
        };
        for (var result : sanitized) {
            assertThat(result).isInstanceOf(AssertionError.class)
                    .hasMessageContaining("SQLSTATE=08001")
                    .hasMessageNotContaining("synthetic").hasNoCause();
            assertThat(result.getSuppressed()).isEmpty();
        }
    }

    @Test
    void unsafeSqlStateIsWithheldAndSafeGateSkipStaysVisible() {
        var handlers = new PostgresPersistenceIT.RedactedFailures();
        var result = catchThrowable(() -> handlers.handleTestExecutionException(null,
                new SQLException("synthetic details", "not-a-safe-state")));
        assertThat(result).hasMessageContaining("SQLSTATE=unavailable")
                .hasMessageNotContaining("not-a-safe-state").hasNoCause();
        var skip = new TestAbortedException("Missing required environment variables: JOBGUARD_IT_AUTHORIZED");
        assertThat(catchThrowable(() -> handlers.handleBeforeAllMethodExecutionException(null, skip)))
                .isSameAs(skip);
    }
}
