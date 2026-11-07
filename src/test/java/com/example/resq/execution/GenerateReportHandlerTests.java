package com.example.resq.execution;

import java.time.Duration;

import com.example.resq.job.JobStatus;
import com.example.resq.job.JobType;
import com.example.resq.retry.RetryPolicy;
import org.junit.jupiter.api.Test;

import static com.example.resq.execution.ReportPayload.SimulationMode.*;
import static org.junit.jupiter.api.Assertions.*;

class GenerateReportHandlerTests {

    private final GenerateReportHandler handler = new GenerateReportHandler();

    @Test
    void reportsSupportedTypeAndReturnsASimulatedResult() {
        assertEquals(JobType.GENERATE_REPORT, handler.jobType());
        assertEquals("Simulated report: monthly-sales (CSV)",
                handler.execute(new ReportPayload("monthly-sales", "CSV", NONE), 1));
    }

    @Test
    void temporaryFailureDependsOnAttemptNumberNotMutableHandlerState() {
        ReportPayload payload = new ReportPayload("sales", "CSV", TRANSIENT);
        assertThrows(GenerateReportHandler.TransientFailureException.class, () -> handler.execute(payload, 1));
        assertEquals("Simulated report: sales (CSV)", handler.execute(payload, 2));
        assertThrows(GenerateReportHandler.TransientFailureException.class, () -> handler.execute(payload, 1));
        assertEquals("Simulated report: sales (CSV)", new GenerateReportHandler().execute(payload, 2));
    }

    @Test
    void permanentFailureOccursOnEveryAttempt() {
        ReportPayload payload = new ReportPayload("sales", "CSV", PERMANENT);
        for (int attempt : new int[]{1, 2, Integer.MAX_VALUE}) {
            assertThrows(GenerateReportHandler.PermanentFailureException.class,
                    () -> handler.execute(payload, attempt));
        }
    }

    @Test
    void rejectsInvalidInvocation() {
        assertThrows(NullPointerException.class, () -> handler.execute(null, 1));
        ReportPayload payload = new ReportPayload("sales", "CSV", NONE);
        for (int attempt : new int[]{Integer.MIN_VALUE, -1, 0}) {
            assertThrows(IllegalArgumentException.class, () -> handler.execute(payload, attempt));
        }
    }

    @Test
    void temporaryFailureCanFollowExistingPolicyAndCompleteOnSecondAttempt() {
        RetryPolicy policy = new RetryPolicy(3, Duration.ofSeconds(1), Duration.ofSeconds(30));
        ReportPayload payload = new ReportPayload("sales", "CSV", TRANSIENT);
        JobStatus status = JobStatus.PENDING.transitionTo(JobStatus.PROCESSING);

        assertThrows(GenerateReportHandler.TransientFailureException.class, () -> handler.execute(payload, 1));
        assertEquals(Duration.ofSeconds(1), policy.retryDelayAfterFailure(1, true).orElseThrow());
        status = status.transitionTo(JobStatus.RETRY_WAIT).transitionTo(JobStatus.PROCESSING);
        assertEquals("Simulated report: sales (CSV)", handler.execute(payload, 2));
        status = status.transitionTo(JobStatus.COMPLETED);
        assertEquals(JobStatus.COMPLETED, status);
    }

    @Test
    void permanentFailureGoesDeadWithoutRetryDespiteRemainingBudget() {
        RetryPolicy policy = new RetryPolicy(3, Duration.ofSeconds(1), Duration.ofSeconds(30));
        ReportPayload payload = new ReportPayload("sales", "CSV", PERMANENT);
        JobStatus status = JobStatus.PENDING.transitionTo(JobStatus.PROCESSING);
        assertThrows(GenerateReportHandler.PermanentFailureException.class, () -> handler.execute(payload, 1));
        assertTrue(policy.retryDelayAfterFailure(1, false).isEmpty());
        assertEquals(JobStatus.DEAD, status.transitionTo(JobStatus.DEAD));
    }

    @Test
    void temporaryFailureWithOneAttemptBudgetIsStillExhausted() {
        RetryPolicy policy = new RetryPolicy(1, Duration.ofSeconds(1), Duration.ofSeconds(30));
        ReportPayload payload = new ReportPayload("sales", "CSV", TRANSIENT);
        JobStatus status = JobStatus.PENDING.transitionTo(JobStatus.PROCESSING);
        assertThrows(GenerateReportHandler.TransientFailureException.class, () -> handler.execute(payload, 1));
        assertTrue(policy.retryDelayAfterFailure(1, true).isEmpty());
        assertEquals(JobStatus.DEAD, status.transitionTo(JobStatus.DEAD));
    }
}
