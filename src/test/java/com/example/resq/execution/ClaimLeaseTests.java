package com.example.resq.execution;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import com.example.resq.job.JobStatus;
import static org.junit.jupiter.api.Assertions.*;

class ClaimLeaseTests {
    @Test
    void expiresAtBoundaryAndRejectsStaleClaimsOwnersIdsAndStates() {
        UUID id = UUID.randomUUID();
        Instant expiry = Instant.parse("2026-12-30T00:00:00Z");
        var lease = new ClaimLease(id, "worker-1", 2, expiry);
        assertTrue(lease.permitsOutcome(id, JobStatus.PROCESSING, "worker-1", 2, expiry.minusNanos(1)));
        assertFalse(lease.permitsOutcome(id, JobStatus.PROCESSING, "worker-1", 2, expiry));
        assertFalse(lease.permitsOutcome(id, JobStatus.PROCESSING, "worker-2", 2, expiry.minusSeconds(1)));
        assertFalse(lease.permitsOutcome(id, JobStatus.PROCESSING, "worker-1", 1, expiry.minusSeconds(1)));
        assertFalse(lease.permitsOutcome(UUID.randomUUID(), JobStatus.PROCESSING, "worker-1", 2, expiry.minusSeconds(1)));
        assertFalse(lease.permitsOutcome(id, JobStatus.COMPLETED, "worker-1", 2, expiry.minusSeconds(1)));
        assertTrue(lease.needsRecovery(JobStatus.PROCESSING, expiry));
        assertTrue(lease.needsRecovery(JobStatus.PROCESSING, expiry.plusSeconds(1)));
        assertFalse(lease.needsRecovery(JobStatus.PROCESSING, expiry.minusNanos(1)));
        assertFalse(lease.needsRecovery(JobStatus.COMPLETED, expiry));
    }

    @Test
    void settingsAndClaimsRejectInvalidConfiguration() {
        Duration second = Duration.ofSeconds(1);
        assertThrows(IllegalArgumentException.class, () -> new WorkerSettings(0, second, second, second));
        assertThrows(IllegalArgumentException.class, () -> new WorkerSettings(1, second, second, second));
        assertThrows(IllegalArgumentException.class, () -> new WorkerSettings(1, Duration.ZERO, second, second));
        assertThrows(IllegalArgumentException.class, () -> new WorkerSettings(1, second, second.negated(), second));
        assertThrows(IllegalArgumentException.class, () -> new WorkerSettings(1, second, Duration.ofMillis(100), Duration.ZERO));
        assertThrows(NullPointerException.class, () -> new WorkerSettings(1, null, second, second));
        assertThrows(IllegalArgumentException.class, () -> new ClaimLease(UUID.randomUUID(), "", 1, Instant.EPOCH));
        assertThrows(IllegalArgumentException.class, () -> new ClaimLease(UUID.randomUUID(), "w", 0, Instant.EPOCH));
        assertDoesNotThrow(() -> new WorkerSettings(2, Duration.ofSeconds(30), second, Duration.ofMinutes(1)));
    }
}
