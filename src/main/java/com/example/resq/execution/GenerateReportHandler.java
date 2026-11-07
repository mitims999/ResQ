package com.example.resq.execution;

import java.util.Objects;

import com.example.resq.job.JobType;

/** Stateless, deterministic simulation. Does not create files or perform external effects. */
public final class GenerateReportHandler implements JobHandler<ReportPayload> {

    @Override
    public JobType jobType() {
        return JobType.GENERATE_REPORT;
    }

    @Override
    public Class<ReportPayload> payloadType() {
        return ReportPayload.class;
    }

    /**
     * Executes one attempt only; the caller supplies its one-based attempt number.
     * TRANSIENT fails attempt 1 and succeeds on later attempts. PERMANENT always fails.
     * This method neither retries nor changes job state.
     */
    @Override
    public String execute(ReportPayload payload, int attemptNumber) {
        Objects.requireNonNull(payload, "payload must not be null");
        if (attemptNumber < 1) {
            throw new IllegalArgumentException("attemptNumber must be at least 1");
        }
        switch (payload.simulateFailure()) {
            case TRANSIENT -> {
                if (attemptNumber == 1) {
                    throw new TransientFailureException("Simulated temporary report dependency failure");
                }
            }
            case PERMANENT -> throw new PermanentFailureException("Simulated permanent report failure");
            case NONE -> { }
        }
        return "Simulated report: " + payload.reportName() + " (" + payload.format() + ")";
    }

    public static final class TransientFailureException extends RuntimeException {
        public TransientFailureException(String message) {
            super(message);
        }
    }

    public static final class PermanentFailureException extends RuntimeException {
        public PermanentFailureException(String message) {
            super(message);
        }
    }
}
