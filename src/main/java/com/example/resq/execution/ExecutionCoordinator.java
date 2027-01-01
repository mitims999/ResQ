package com.example.resq.execution;

import java.util.Objects;
import com.example.resq.job.JobStatus;
import com.example.resq.job.JobType;
import com.example.resq.retry.RetryPolicy;

/** Synchronous one-attempt coordinator. Future caller must verify/fence claims and persist outcomes. */
public final class ExecutionCoordinator {
    private final JobHandlerRegistry handlers;

    public ExecutionCoordinator(JobHandlerRegistry handlers) { this.handlers = Objects.requireNonNull(handlers); }

    public ExecutionDecision execute(JobStatus current, JobType type, Object payload, int attemptsStarted,
            RetryPolicy policy) {
        Objects.requireNonNull(policy);
        Objects.requireNonNull(type);
        if (current != JobStatus.PROCESSING || attemptsStarted < 1 || attemptsStarted > policy.maxAttempts()) {
            throw new IllegalArgumentException("A processing job with a valid started attempt is required");
        }
        ExecutionOutcome outcome;
        try {
            outcome = ExecutionOutcome.success(handlers.execute(type, payload, attemptsStarted));
        } catch (RuntimeException failure) {
            outcome = ExecutionOutcome.failed(FailureKind.classify(failure));
        }
        if (outcome.succeeded()) {
            return new ExecutionDecision(current.transitionTo(JobStatus.COMPLETED), null, outcome);
        }
        var delay = policy.retryDelayAfterFailure(attemptsStarted, outcome.failure() == FailureKind.TRANSIENT);
        return new ExecutionDecision(current.transitionTo(delay.isPresent() ? JobStatus.RETRY_WAIT : JobStatus.DEAD),
                delay.orElse(null), outcome);
    }
}
