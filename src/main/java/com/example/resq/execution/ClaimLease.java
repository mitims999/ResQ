package com.example.resq.execution;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import com.example.resq.job.JobStatus;

/** Pure advisory checks. Only an atomic SQL predicate can enforce these against concurrent writers. */
public record ClaimLease(UUID jobId, String owner, long version, Instant expiresAt) {
    public ClaimLease {
        Objects.requireNonNull(jobId);
        Objects.requireNonNull(expiresAt);
        if (owner == null || owner.isBlank() || owner.length() > 100 || version < 1) {
            throw new IllegalArgumentException("A claim requires a valid owner and positive version");
        }
    }

    public boolean expired(Instant databaseNow) { return !Objects.requireNonNull(databaseNow).isBefore(expiresAt); }

    public boolean permitsOutcome(UUID observedId, JobStatus state, String observedOwner, long observedVersion,
                                  Instant databaseNow) {
        return jobId.equals(observedId) && state == JobStatus.PROCESSING && owner.equals(observedOwner)
                && version == observedVersion && !expired(databaseNow);
    }

    public boolean needsRecovery(JobStatus state, Instant databaseNow) {
        return state == JobStatus.PROCESSING && expired(databaseNow);
    }
}
