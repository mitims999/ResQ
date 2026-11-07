package com.example.resq.execution;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.example.resq.job.JobType;

/** Immutable registrations, assembled before use; no Spring or worker dependency. */
public final class JobHandlerRegistry {

    private final Map<JobType, JobHandler<?>> handlers;

    /** Default supported handlers. Explicit constructor accepts future registrations. */
    public JobHandlerRegistry() {
        this(List.of(new GenerateReportHandler()));
    }

    public JobHandlerRegistry(Collection<? extends JobHandler<?>> registrations) {
        Objects.requireNonNull(registrations, "registrations must not be null");
        Map<JobType, JobHandler<?>> registered = new EnumMap<>(JobType.class);
        for (JobHandler<?> handler : registrations) {
            Objects.requireNonNull(handler, "handler must not be null");
            JobType type = Objects.requireNonNull(handler.jobType(), "handler jobType must not be null");
            Objects.requireNonNull(handler.payloadType(), "handler payloadType must not be null");
            if (registered.putIfAbsent(type, handler) != null) {
                throw new IllegalArgumentException("Duplicate handler registration for job type: " + type);
            }
        }
        handlers = Map.copyOf(registered);
    }

    public JobHandler<?> handlerFor(JobType type) {
        Objects.requireNonNull(type, "jobType must not be null");
        JobHandler<?> handler = handlers.get(type);
        if (handler == null) {
            throw new IllegalArgumentException("No handler registered for job type: " + type);
        }
        return handler;
    }

    /** Dispatch already constructed Java payloads; this is not JSON deserialization. */
    public String execute(JobType type, Object payload, int attemptNumber) {
        return executeHandler(handlerFor(type), payload, attemptNumber);
    }

    private static <P> String executeHandler(JobHandler<P> handler, Object payload, int attemptNumber) {
        Class<P> payloadType = handler.payloadType();
        if (!payloadType.isInstance(payload)) {
            throw new IllegalArgumentException("Expected payload type " + payloadType.getSimpleName()
                    + " for job type: " + handler.jobType());
        }
        return handler.execute(payloadType.cast(payload), attemptNumber);
    }
}
