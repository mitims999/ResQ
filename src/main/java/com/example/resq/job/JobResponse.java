package com.example.resq.job;

import java.time.Instant;
import java.util.UUID;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Public snapshot. Never exposes raw payloads, storage diagnostics or untrusted stored error text.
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

    public static JobResponse from(JobEntity job) {
        return new JobResponse(Objects.requireNonNull(job.getId()), Objects.requireNonNull(job.getJobType()),
                Objects.requireNonNull(job.getStatus()), job.getAttemptCount(), job.getMaxAttempts(),
                Objects.requireNonNull(job.getCreatedAt()), Objects.requireNonNull(job.getUpdatedAt()),
                Objects.requireNonNull(job.getNextRunAt()), job.getCompletedAt(),
                job.getLastError() == null ? null : "Job execution failed; inspect authorized diagnostics");
    }
}
