package com.example.resq.execution;

import java.time.Duration;
import java.util.Objects;
import com.example.resq.job.JobStatus;

/** Proposed next state, not a persisted transition or scheduled retry. */
public record ExecutionDecision(JobStatus nextStatus, Duration retryAfter, ExecutionOutcome outcome) {
    public ExecutionDecision {
        Objects.requireNonNull(nextStatus);
        Objects.requireNonNull(outcome);
        if (nextStatus != JobStatus.COMPLETED && nextStatus != JobStatus.RETRY_WAIT && nextStatus != JobStatus.DEAD) {
            throw new IllegalArgumentException("Invalid execution decision state");
        }
        if (outcome.succeeded() != (nextStatus == JobStatus.COMPLETED)
                || (retryAfter != null) != (nextStatus == JobStatus.RETRY_WAIT)
                || (retryAfter != null && (retryAfter.isNegative() || retryAfter.isZero()))
                || (nextStatus == JobStatus.RETRY_WAIT && outcome.failure() != FailureKind.TRANSIENT)) {
            throw new IllegalArgumentException("Inconsistent execution decision");
        }
    }
}
