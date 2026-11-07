package com.example.resq.job;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Snapshot contract for future persisted jobs. No generated IDs/default state or acceptance factory.
 * A future service must supply a sanitized lastError, never raw exception text or payload secrets.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JobResponse(
        UUID id,
        JobType jobType,
        JobStatus status,
        int attemptCount,
        int maxAttempts,
        Instant createdAt,
        Instant updatedAt,
        Instant nextRunAt,
        Instant completedAt,
        String lastError) {
}
