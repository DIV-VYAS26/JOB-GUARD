package com.jobguard.job;

import java.util.Objects;

/** The lifecycle contract only; claiming and crash recovery are not implemented. */
public enum JobState {
    PENDING,
    PROCESSING,
    RETRY_WAIT,
    COMPLETED,
    DEAD;

    public boolean isTerminal() {
        return this == COMPLETED || this == DEAD;
    }

    public boolean canTransitionTo(JobState next) {
        Objects.requireNonNull(next, "next state must not be null");
        return switch (this) {
            case PENDING, RETRY_WAIT -> next == PROCESSING;
            case PROCESSING -> next == COMPLETED || next == RETRY_WAIT || next == DEAD;
            case COMPLETED, DEAD -> false;
        };
    }

    /** Returns the next state or rejects the transition; does not mutate a job. */
    public JobState transitionTo(JobState next) {
        if (!canTransitionTo(next)) {
            throw new IllegalStateException("Invalid job transition: " + this + " -> " + next);
        }
        return next;
    }
}
