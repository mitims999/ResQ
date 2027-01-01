package com.example.resq.execution;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import com.example.resq.job.JobStatus;
import com.example.resq.job.JobType;
import com.example.resq.retry.RetryPolicy;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionCoordinatorTests {
    private final ExecutionCoordinator coordinator = new ExecutionCoordinator(new JobHandlerRegistry());
    private final RetryPolicy policy = new RetryPolicy(3, Duration.ofSeconds(1), Duration.ofSeconds(10));

    @Test
    void simulatedSuccessTransientRetryAndPermanentDeathUseExistingPolicies() {
        var success = run(ReportPayload.SimulationMode.NONE, 1);
        assertEquals(JobStatus.COMPLETED, success.nextStatus());
        assertTrue(success.outcome().succeeded());
        assertNull(success.retryAfter());
        var temporary = run(ReportPayload.SimulationMode.TRANSIENT, 1);
        assertEquals(JobStatus.RETRY_WAIT, temporary.nextStatus());
        assertEquals(Duration.ofSeconds(1), temporary.retryAfter());
        assertEquals(FailureKind.TRANSIENT, temporary.outcome().failure());
        assertEquals(JobStatus.COMPLETED, run(ReportPayload.SimulationMode.TRANSIENT, 2).nextStatus());
        assertEquals(JobStatus.DEAD, run(ReportPayload.SimulationMode.PERMANENT, 1).nextStatus());
    }

    @Test
    void exhaustionStopsEvenTransientFailureAndUnknownFailureDoesNotRetry() {
        var alwaysTransient = custom(new TransientJobFailure("PRIVATE"));
        var decision = alwaysTransient.execute(JobStatus.PROCESSING, JobType.GENERATE_REPORT, "payload", 3, policy);
        assertEquals(JobStatus.DEAD, decision.nextStatus());
        assertNull(decision.retryAfter());
        assertFalse(decision.outcome().safeError().contains("PRIVATE"));
        var unknown = custom(new IllegalStateException("PRIVATE"))
                .execute(JobStatus.PROCESSING, JobType.GENERATE_REPORT, "payload", 1, policy);
        assertEquals(JobStatus.DEAD, unknown.nextStatus());
        assertEquals(FailureKind.UNEXPECTED, unknown.outcome().failure());
    }

    @Test
    void invalidStatesAndAttemptCountsAreRejectedBeforeExecution() {
        for (JobStatus status : JobStatus.values()) {
            if (status != JobStatus.PROCESSING) {
                assertThrows(IllegalArgumentException.class,
                        () -> coordinator.execute(status, JobType.GENERATE_REPORT, null, 1, policy));
            }
        }
        for (int count : new int[]{0, -1, 4}) {
            assertThrows(IllegalArgumentException.class,
                    () -> coordinator.execute(JobStatus.PROCESSING, JobType.GENERATE_REPORT, null, count, policy));
        }
    }

    @Test
    void classifierUnwrapsOnlyKnownAsyncWrappersAndIgnoresMessages() {
        assertEquals(FailureKind.TRANSIENT, FailureKind.classify(new CompletionException(new TransientJobFailure("x"))));
        assertEquals(FailureKind.PERMANENT, FailureKind.classify(new PermanentJobFailure("x")));
        assertEquals(FailureKind.UNEXPECTED, FailureKind.classify(new RuntimeException("timeout transient retry")));
        assertEquals(FailureKind.UNEXPECTED, FailureKind.classify(new RuntimeException(new TransientJobFailure("x"))));
        assertEquals(FailureKind.UNEXPECTED, FailureKind.classify(null));
        var wrapper = new CompletionException(null, null);
        assertEquals(FailureKind.UNEXPECTED, FailureKind.classify(wrapper));
    }

    @Test
    void invalidOutcomeAndDecisionCombinationsCannotBeConstructed() {
        assertThrows(IllegalArgumentException.class, () -> new ExecutionOutcome(null, null));
        assertThrows(IllegalArgumentException.class, () -> new ExecutionOutcome("x", FailureKind.TRANSIENT));
        assertThrows(IllegalArgumentException.class, () -> new ExecutionDecision(JobStatus.PENDING, null, ExecutionOutcome.success("x")));
        assertThrows(IllegalArgumentException.class, () -> new ExecutionDecision(JobStatus.RETRY_WAIT, Duration.ZERO,
                ExecutionOutcome.failed(FailureKind.TRANSIENT)));
        assertThrows(IllegalArgumentException.class, () -> new ExecutionDecision(JobStatus.COMPLETED, null,
                ExecutionOutcome.failed(FailureKind.PERMANENT)));
        assertThrows(IllegalArgumentException.class, () -> new ExecutionDecision(JobStatus.RETRY_WAIT, Duration.ofSeconds(1),
                ExecutionOutcome.failed(FailureKind.UNEXPECTED)));
    }

    private ExecutionDecision run(ReportPayload.SimulationMode mode, int attempt) {
        return coordinator.execute(JobStatus.PROCESSING, JobType.GENERATE_REPORT,
                new ReportPayload("sales", "CSV", mode), attempt, policy);
    }

    private ExecutionCoordinator custom(RuntimeException failure) {
        JobHandler<String> handler = new JobHandler<>() {
            public JobType jobType() { return JobType.GENERATE_REPORT; }
            public Class<String> payloadType() { return String.class; }
            public String execute(String value, int attempt) { throw failure; }
        };
        return new ExecutionCoordinator(new JobHandlerRegistry(List.of(handler)));
    }
}
