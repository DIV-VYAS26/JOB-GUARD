package com.jobguard.job.persistence;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

import com.jobguard.job.RetryPolicy;

/** Immutable input. A null schedule means database time; a null key means no deduplication. */
public record JobSubmission(String jobType, String payloadJson, RetryPolicy retryPolicy,
                            Instant scheduledAt, String idempotencyKey) {

    static final Instant MIN_TIME = Instant.parse("2000-01-01T00:00:00Z");
    static final Instant MAX_TIME = Instant.parse("2100-01-01T00:00:00Z");
    static final Duration MAX_DELAY = Duration.ofDays(90);
    static final int MAX_PAYLOAD_BYTES = 65_536;

    public JobSubmission {
        validateJobType(jobType);
        Objects.requireNonNull(payloadJson, "payloadJson must not be null");
        Objects.requireNonNull(retryPolicy, "retryPolicy must not be null");
        if (payloadJson.length() > MAX_PAYLOAD_BYTES
                || payloadJson.getBytes(StandardCharsets.UTF_8).length > MAX_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("payload exceeds the input byte limit");
        }
        if (retryPolicy.maxDelay().compareTo(MAX_DELAY) > 0) {
            throw new IllegalArgumentException("persisted retry delay cannot exceed 90 days");
        }
        if (idempotencyKey != null) {
            validateKey(idempotencyKey);
        }
        if (scheduledAt != null) {
            scheduledAt = normalizeSchedule(scheduledAt);
        }
    }

    static void validateJobType(String value) {
        if (value == null || value.length() > 100 || !value.matches("[A-Za-z][A-Za-z0-9_.-]*")) {
            throw new IllegalArgumentException("invalid job type");
        }
    }

    static void validateKey(String value) {
        if (value == null || value.isBlank() || value.codePointCount(0, value.length()) > 200
                || !value.equals(value.strip()) || value.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("invalid idempotency key");
        }
    }

    private static Instant normalizeSchedule(Instant value) {
        if (value.isBefore(MIN_TIME) || !value.isBefore(MAX_TIME)) {
            throw new IllegalArgumentException("schedule is outside the supported timestamp range");
        }
        int remainder = value.getNano() % 1_000;
        var rounded = remainder == 0 ? value : value.plusNanos(1_000 - remainder);
        if (!rounded.isBefore(MAX_TIME)) {
            throw new IllegalArgumentException("rounded schedule is outside the supported timestamp range");
        }
        return rounded;
    }

    @Override
    public String toString() {
        return "JobSubmission[type=" + jobType + ", payload/key redacted]";
    }
}
