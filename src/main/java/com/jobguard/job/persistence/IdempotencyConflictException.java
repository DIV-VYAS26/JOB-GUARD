package com.jobguard.job.persistence;

/** Same type/key was previously submitted with different immutable input. */
public final class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException() {
        super("Idempotency key is already associated with a different submission");
    }
}
