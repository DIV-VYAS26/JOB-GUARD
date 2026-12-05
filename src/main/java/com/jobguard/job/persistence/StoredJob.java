package com.jobguard.job.persistence;

import java.time.Instant;
import java.util.UUID;

import com.jobguard.job.JobState;
import com.jobguard.job.RetryPolicy;

/** Read-only database snapshot, not a mutable worker entity. Nullable fields mirror SQL. */
public record StoredJob(UUID id, String jobType, String payloadJson, JobState status,
                        int attemptCount, RetryPolicy retryPolicy, Instant scheduledAt,
                        Instant nextAttemptAt, Instant createdAt, Instant updatedAt,
                        Instant lastStartedAt, Instant finishedAt, String workerId,
                        UUID claimToken, Instant leaseExpiresAt, String idempotencyKey) {

    @Override
    public String toString() {
        return "StoredJob[id=" + id + ", status=" + status + ", payload/key/ownership redacted]";
    }
}
