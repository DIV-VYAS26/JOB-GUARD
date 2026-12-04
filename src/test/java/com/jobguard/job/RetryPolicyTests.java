package com.jobguard.job;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class RetryPolicyTests {

    private final RetryPolicy policy = new RetryPolicy(6, Duration.ofSeconds(2), 2,
            Duration.ofSeconds(10));

    @ParameterizedTest
    @CsvSource({"1, 2", "2, 4", "3, 8", "4, 10", "5, 10"})
    void calculatesFirstRetryGrowthAndCap(int failedAttempt, long expectedSeconds) {
        assertThat(policy.delayAfterFailure(failedAttempt)).isEqualTo(Duration.ofSeconds(expectedSeconds));
        assertThat(policy.delayAfterFailure(failedAttempt)).isEqualTo(policy.delayAfterFailure(failedAttempt));
    }

    @ParameterizedTest
    @CsvSource({"0, false", "1, false", "5, false", "6, true", "7, true",
            "2147483647, true"})
    void exhaustionCountsTotalAttemptsIncludingInitialExecution(int completed, boolean exhausted) {
        assertThat(policy.isExhausted(completed)).isEqualTo(exhausted);
    }

    @Test
    void oneTotalAttemptDisablesRetries() {
        var noRetries = new RetryPolicy(1, Duration.ofSeconds(1), 2, Duration.ofSeconds(10));
        assertThat(noRetries.isExhausted(0)).isFalse();
        assertThat(noRetries.isExhausted(1)).isTrue();
        assertThatIllegalArgumentException().isThrownBy(() -> noRetries.delayAfterFailure(1));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 6, 7, Integer.MAX_VALUE})
    void rejectsDelayForUnstartedOrExhaustedAttempts(int failedAttempt) {
        assertThatIllegalArgumentException().isThrownBy(() -> policy.delayAfterFailure(failedAttempt));
    }

    @Test
    void rejectsNegativeCompletedAttempts() {
        assertThatIllegalArgumentException().isThrownBy(() -> policy.isExhausted(-1));
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0})
    void rejectsInvalidAttemptLimits(int maxAttempts) {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new RetryPolicy(maxAttempts, Duration.ofSeconds(1), 2, Duration.ofSeconds(10)));
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1, 0})
    void rejectsInvalidMultipliers(long multiplier) {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new RetryPolicy(3, Duration.ofSeconds(1), multiplier, Duration.ofSeconds(10)));
    }

    @Test
    void rejectsInvalidDurationsAndReversedBounds() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new RetryPolicy(3, Duration.ZERO, 2, Duration.ofSeconds(10)));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new RetryPolicy(3, Duration.ofNanos(-1), 2, Duration.ofSeconds(10)));
        for (var max : new Duration[] {Duration.ofSeconds(-1), Duration.ZERO, Duration.ofNanos(1)}) {
            assertThatIllegalArgumentException().isThrownBy(() ->
                    new RetryPolicy(3, Duration.ofSeconds(1), 2, max));
        }
    }

    @Test
    void rejectsNullDurations() {
        assertThatNullPointerException().isThrownBy(() ->
                new RetryPolicy(3, null, 2, Duration.ofSeconds(10)));
        assertThatNullPointerException().isThrownBy(() ->
                new RetryPolicy(3, Duration.ofSeconds(1), 2, null));
    }

    @Test
    void preservesNanosecondPrecisionAndCapsExactly() {
        var nanos = new RetryPolicy(5, Duration.ofNanos(1), 3, Duration.ofNanos(9));
        assertThat(nanos.delayAfterFailure(1)).isEqualTo(Duration.ofNanos(1));
        assertThat(nanos.delayAfterFailure(2)).isEqualTo(Duration.ofNanos(3));
        assertThat(nanos.delayAfterFailure(3)).isEqualTo(Duration.ofNanos(9));
        assertThat(nanos.delayAfterFailure(4)).isEqualTo(Duration.ofNanos(9));
    }

    @Test
    void equalInitialAndMaximumDelayStaysCapped() {
        var capped = new RetryPolicy(4, Duration.ofSeconds(5), 2, Duration.ofSeconds(5));
        assertThat(capped.delayAfterFailure(1)).isEqualTo(Duration.ofSeconds(5));
        assertThat(capped.delayAfterFailure(3)).isEqualTo(Duration.ofSeconds(5));
    }

    @Test
    @Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void constantBackoffHandlesLargestAttemptNumberWithoutIteration() {
        var constant = new RetryPolicy(Integer.MAX_VALUE, Duration.ofNanos(1), 1,
                Duration.ofSeconds(Long.MAX_VALUE));
        assertThat(constant.delayAfterFailure(Integer.MAX_VALUE - 1)).isEqualTo(Duration.ofNanos(1));
        assertThat(constant.isExhausted(Integer.MAX_VALUE)).isTrue();
    }

    @Test
    @Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void hugeAttemptNumberReachesCapWithoutOverflowOrBillionsOfIterations() {
        var huge = new RetryPolicy(Integer.MAX_VALUE, Duration.ofNanos(1), 2,
                Duration.ofSeconds(Long.MAX_VALUE, 999_999_999));
        assertThat(huge.delayAfterFailure(Integer.MAX_VALUE - 1)).isEqualTo(huge.maxDelay());
    }

    @Test
    void multiplicationOverflowSaturatesAtMaximumDuration() {
        var maximum = Duration.ofSeconds(Long.MAX_VALUE, 999_999_999);
        var overflow = new RetryPolicy(4, Duration.ofSeconds(Long.MAX_VALUE / 2 + 1), 2, maximum);
        assertThat(overflow.delayAfterFailure(2)).isEqualTo(maximum);
    }

    @Test
    void largestMultiplierDoesNotOverflowOrRequireNanosecondConversion() {
        var maximum = Duration.ofSeconds(Long.MAX_VALUE, 999_999_999);
        var large = new RetryPolicy(4, Duration.ofSeconds(1), Long.MAX_VALUE, maximum);
        assertThat(large.delayAfterFailure(2)).isEqualTo(Duration.ofSeconds(Long.MAX_VALUE));
        assertThat(large.delayAfterFailure(3)).isEqualTo(maximum);
    }

    @ParameterizedTest
    @CsvSource({
            "12, 1, 1, 100",
            "12, 1, 2, 100",
            "12, 1750000000, 2, 5000000000",
            "12, 100, 3, 100",
            "12, 2, 9223372036854775807, 1000"
    })
    void delaysStayNondecreasingAndWithinConfiguredBounds(int maxAttempts, long initialNanos,
                                                         long multiplier, long maxNanos) {
        var candidate = new RetryPolicy(maxAttempts, Duration.ofNanos(initialNanos), multiplier,
                Duration.ofNanos(maxNanos));
        var previous = candidate.initialDelay();
        for (int failedAttempt = 1; failedAttempt < candidate.maxAttempts(); failedAttempt++) {
            var delay = candidate.delayAfterFailure(failedAttempt);
            assertThat(delay).as("delay after failure %s for %s", failedAttempt, candidate)
                    .isGreaterThanOrEqualTo(previous)
                    .isGreaterThanOrEqualTo(candidate.initialDelay())
                    .isLessThanOrEqualTo(candidate.maxDelay());
            previous = delay;
        }
    }

    @Test
    void fractionalSecondDelaysGrowAcrossSecondBoundariesAndCap() {
        var fractional = new RetryPolicy(4, Duration.ofMillis(1750), 2, Duration.ofSeconds(5));
        assertThat(fractional.delayAfterFailure(1)).isEqualTo(Duration.ofMillis(1750));
        assertThat(fractional.delayAfterFailure(2)).isEqualTo(Duration.ofMillis(3500));
        assertThat(fractional.delayAfterFailure(3)).isEqualTo(Duration.ofSeconds(5));
    }
}
