package com.example.resq.job;

import java.util.Objects;

/** Structural lifecycle rules; ownership, timing, and authorization need separate checks. */
public enum JobStatus {
    PENDING,
    PROCESSING,
    RETRY_WAIT,
    COMPLETED,
    DEAD;

    public boolean canTransitionTo(JobStatus target) {
        Objects.requireNonNull(target, "target must not be null");
        return switch (this) {
            case PENDING, RETRY_WAIT -> target == PROCESSING;
            case PROCESSING -> target == RETRY_WAIT || target == COMPLETED || target == DEAD;
            case COMPLETED -> false;
            case DEAD -> target == PENDING;
        };
    }

    /** Returns the new status, or rejects an invalid edge. Does not mutate a job. */
    public JobStatus transitionTo(JobStatus target) {
        if (!canTransitionTo(target)) {
            throw new IllegalStateException("Invalid job transition: " + this + " -> " + target);
        }
        return target;
    }
}
