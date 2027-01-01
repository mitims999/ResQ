package com.example.resq.job;

import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Owns the outer transaction. Returning normally means the transaction manager committed. */
@Service
public class JobSubmissionService {
    private final JobRepository jobs;
    private final JsonMapper json;
    private final TransactionTemplate transaction;
    private final int maxAttempts;

    public JobSubmissionService(JobRepository jobs, JsonMapper json, PlatformTransactionManager manager,
            @Value("${resq.jobs.max-attempts:3}") int maxAttempts) {
        if (maxAttempts < 1) { throw new IllegalArgumentException("maxAttempts must be positive"); }
        this.jobs = jobs;
        this.json = json;
        this.maxAttempts = maxAttempts;
        transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public JobResponse submit(JobRequest request, String key) {
        if (request == null || request.jobType() == null || request.payload() == null) {
            throw new JobExceptions.InvalidRequest("jobType and payload are required");
        }
        if (key != null && !key.matches("[A-Za-z0-9._-]{1,200}")) {
            throw new JobExceptions.InvalidRequest("Idempotency-Key must contain 1 to 200 letters, digits, dots, underscores or hyphens");
        }
        // Joining an outer transaction would make a successful return occur before its commit.
        // A future webhook needs a separate internal contract, not REQUIRES_NEW here.
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Submission must own its outer transaction");
        }
        String fingerprint = key == null ? null : RequestFingerprint.of(request);
        String payload = json.writeValueAsString(request.payload());
        UUID id = UUID.randomUUID();
        try {
            return Objects.requireNonNull(transaction.execute(status -> {
                int inserted = jobs.insertIfAbsent(id, request.jobType().name(), payload, maxAttempts, key, fingerprint);
                JobEntity row;
                if (inserted == 1) {
                    row = jobs.findById(id).orElseThrow(() -> unavailable("Inserted job was not readable"));
                } else if (inserted == 0 && key != null) {
                    row = jobs.findByIdempotencyKey(key)
                            .orElseThrow(() -> unavailable("Conflicting job was not readable"));
                    if (!fingerprint.equals(row.getRequestFingerprint())) { throw new JobExceptions.Conflict(); }
                } else {
                    throw unavailable("Unexpected insert result");
                }
                return JobResponse.from(row);
            }));
        } catch (DataAccessException | TransactionException failure) {
            throw new JobExceptions.Unavailable(failure);
        }
    }

    private static JobExceptions.Unavailable unavailable(String safeReason) {
        return new JobExceptions.Unavailable(new IllegalStateException(safeReason));
    }
}
