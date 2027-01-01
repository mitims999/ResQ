package com.example.resq.job;

import java.time.Instant;
import java.util.UUID;
import com.example.resq.execution.ReportPayload;
import org.springframework.test.util.ReflectionTestUtils;

final class JobFixtures {
    static JobRequest request(String name) {
        return new JobRequest(JobType.GENERATE_REPORT,
                new ReportPayload(name, "CSV", ReportPayload.SimulationMode.NONE));
    }

    static JobEntity row(UUID id, JobStatus status, String fingerprint) {
        var row = new JobEntity();
        ReflectionTestUtils.setField(row, "id", id);
        ReflectionTestUtils.setField(row, "jobType", JobType.GENERATE_REPORT);
        ReflectionTestUtils.setField(row, "status", status);
        ReflectionTestUtils.setField(row, "maxAttempts", 3);
        ReflectionTestUtils.setField(row, "requestFingerprint", fingerprint);
        for (String field : new String[]{"createdAt", "updatedAt", "nextRunAt"}) {
            ReflectionTestUtils.setField(row, field, Instant.parse("2026-12-30T00:00:00Z"));
        }
        return row;
    }
}
