package com.jobguard.job;

import java.time.Duration;
import java.util.Objects;

/**
 * Immutable, deterministic retry configuration. maxAttempts includes the initial
 * execution: zero attempts have completed before execution, and the first failure
 * completes attempt 1. After failure n, delay = min(maxDelay, initialDelay *
 * multiplier^(n - 1)). No retry is permitted after n >= maxAttempts.
 * The multiplier is a whole number >= 1; a value of 1 gives constant backoff.
 */
public record RetryPolicy(int maxAttempts, Duration initialDelay, long multiplier,
                          Duration maxDelay) {

    public RetryPolicy {
        Objects.requireNonNull(initialDelay, "initialDelay must not be null");
        Objects.requireNonNull(maxDelay, "maxDelay must not be null");
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1");
        }
        if (initialDelay.isNegative() || initialDelay.isZero()) {
            throw new IllegalArgumentException("initialDelay must be positive");
        }
        if (maxDelay.compareTo(initialDelay) < 0) {
            throw new IllegalArgumentException("maxDelay must be at least initialDelay");
        }
        if (multiplier < 1) {
            throw new IllegalArgumentException("multiplier must be at least 1");
        }
    }

    /** Accepts zero before execution and counts at/above the limit as exhausted. */
    public boolean isExhausted(int completedAttempts) {
        if (completedAttempts < 0) {
            throw new IllegalArgumentException("completedAttempts must not be negative");
        }
        return completedAttempts >= maxAttempts;
    }

    /** Requires a completed failed attempt with another attempt still available. */
    public Duration delayAfterFailure(int failedAttempt) {
        if (failedAttempt < 1 || isExhausted(failedAttempt)) {
            throw new IllegalArgumentException("failedAttempt must be between 1 and maxAttempts - 1");
        }
        if (multiplier == 1) {
            return initialDelay;
        }
        Duration delay = initialDelay;
        for (int exponent = 1; exponent < failedAttempt; exponent++) {
            try {
                delay = delay.multipliedBy(multiplier);
            } catch (ArithmeticException overflow) {
                // Positive multiplication exceeded Duration's range, hence also the cap.
                return maxDelay;
            }
            if (delay.compareTo(maxDelay) >= 0) {
                return maxDelay;
            }
        }
        return delay;
    }
}
