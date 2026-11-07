package com.example.resq.job;

import com.example.resq.execution.ReportPayload;
import jakarta.validation.constraints.NotNull;

/** Submission contract only: this DTO does not accept, execute, or store a job. */
public record JobRequest(
        @NotNull(message = "jobType is required") JobType jobType,
        @NotNull(message = "payload is required") ReportPayload payload) {
}
