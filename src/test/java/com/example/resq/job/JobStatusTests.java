package com.example.resq.job;

import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JobStatusTests {

    @Test
    void validatesEveryPairOfStatusesAgainstTheSpecifiedGraph() {
        Set<String> validEdges = Set.of(
                "PENDING->PROCESSING", "RETRY_WAIT->PROCESSING",
                "PROCESSING->COMPLETED", "PROCESSING->RETRY_WAIT", "PROCESSING->DEAD",
                "DEAD->PENDING");

        for (JobStatus source : JobStatus.values()) {
            for (JobStatus target : JobStatus.values()) {
                String edge = source + "->" + target;
                boolean allowed = validEdges.contains(edge);
                assertEquals(allowed, source.canTransitionTo(target), edge);
                if (allowed) {
                    assertEquals(target, source.transitionTo(target), edge);
                } else {
                    assertThrows(IllegalStateException.class, () -> source.transitionTo(target), edge);
                }
            }
        }
    }

    @Test
    void rejectsNullTargets() {
        assertThrows(NullPointerException.class, () -> JobStatus.PENDING.canTransitionTo(null));
        assertThrows(NullPointerException.class, () -> JobStatus.PENDING.transitionTo(null));
    }

    @Test
    void failedAttemptCanRetryAndThenCompleteSuccessfully() {
        JobStatus status = JobStatus.PENDING.transitionTo(JobStatus.PROCESSING);
        status = status.transitionTo(JobStatus.RETRY_WAIT);
        status = status.transitionTo(JobStatus.PROCESSING);
        status = status.transitionTo(JobStatus.COMPLETED);

        assertEquals(JobStatus.COMPLETED, status);
        assertThrows(IllegalStateException.class,
                () -> JobStatus.COMPLETED.transitionTo(JobStatus.PROCESSING));
    }
}
