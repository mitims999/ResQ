package com.example.resq.execution;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.example.resq.job.JobType;
import org.junit.jupiter.api.Test;

import static com.example.resq.execution.ReportPayload.SimulationMode.*;
import static org.junit.jupiter.api.Assertions.*;

class JobHandlerRegistryTests {

    @Test
    void returnsTheRegisteredHandlerInstance() {
        GenerateReportHandler handler = new GenerateReportHandler();
        JobHandlerRegistry registry = new JobHandlerRegistry(List.of(handler));
        assertSame(handler, registry.handlerFor(JobType.GENERATE_REPORT));
        assertEquals(ReportPayload.class, handler.payloadType());
    }

    @Test
    void defaultsRegisterGenerateReportAndDelegateItsResult() {
        JobHandlerRegistry registry = new JobHandlerRegistry();
        assertInstanceOf(GenerateReportHandler.class, registry.handlerFor(JobType.GENERATE_REPORT));
        assertEquals("Simulated report: sales (CSV)", registry.execute(JobType.GENERATE_REPORT,
                new ReportPayload("sales", "CSV", NONE), 1));
    }

    @Test
    void missingRegistrationHasAClearErrorForLookupAndDispatch() {
        JobHandlerRegistry registry = new JobHandlerRegistry(List.of());
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> registry.handlerFor(JobType.GENERATE_REPORT));
        assertEquals("No handler registered for job type: GENERATE_REPORT", error.getMessage());
        assertThrows(IllegalArgumentException.class, () -> registry.execute(JobType.GENERATE_REPORT,
                new ReportPayload("sales", "CSV", NONE), 1));
    }

    @Test
    void rejectsDuplicateTypesInsteadOfReplacingAHandler() {
        GenerateReportHandler handler = new GenerateReportHandler();
        for (List<GenerateReportHandler> registrations : List.of(
                List.of(handler, handler), List.of(handler, new GenerateReportHandler()))) {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> new JobHandlerRegistry(registrations));
            assertEquals("Duplicate handler registration for job type: GENERATE_REPORT", error.getMessage());
        }
    }

    @Test
    void registrationsAreASnapshotOfTheInputCollection() {
        GenerateReportHandler handler = new GenerateReportHandler();
        List<JobHandler<?>> registrations = new ArrayList<>(List.of(handler));
        JobHandlerRegistry registry = new JobHandlerRegistry(registrations);
        registrations.clear();
        assertSame(handler, registry.handlerFor(JobType.GENERATE_REPORT));
    }

    @Test
    void delegatesTransientAndPermanentFailuresWithoutWrappingThem() {
        JobHandlerRegistry registry = new JobHandlerRegistry();
        ReportPayload temporary = new ReportPayload("sales", "CSV", TRANSIENT);
        assertThrows(GenerateReportHandler.TransientFailureException.class,
                () -> registry.execute(JobType.GENERATE_REPORT, temporary, 1));
        assertEquals("Simulated report: sales (CSV)", registry.execute(JobType.GENERATE_REPORT, temporary, 2));
        assertThrows(GenerateReportHandler.PermanentFailureException.class,
                () -> registry.execute(JobType.GENERATE_REPORT,
                        new ReportPayload("sales", "CSV", PERMANENT), 1));
    }

    @Test
    void rejectsIncorrectOrNullPayloadsClearly() {
        JobHandlerRegistry registry = new JobHandlerRegistry();
        for (Object payload : Arrays.asList("not a report payload", null)) {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> registry.execute(JobType.GENERATE_REPORT, payload, 1));
            assertEquals("Expected payload type ReportPayload for job type: GENERATE_REPORT", error.getMessage());
        }
    }

    @Test
    void preservesHandlerAttemptValidation() {
        JobHandlerRegistry registry = new JobHandlerRegistry();
        assertThrows(IllegalArgumentException.class, () -> registry.execute(JobType.GENERATE_REPORT,
                new ReportPayload("sales", "CSV", NONE), 0));
    }

    @Test
    void rejectsNullRegistrationInputsAndLookupType() {
        assertThrows(NullPointerException.class, () -> new JobHandlerRegistry(null));
        assertThrows(NullPointerException.class,
                () -> new JobHandlerRegistry(Arrays.asList((JobHandler<?>) null)));
        assertThrows(NullPointerException.class, () -> new JobHandlerRegistry().handlerFor(null));
    }

    @Test
    void canDispatchAnotherPayloadClassWithoutChangingTheRegistry() {
        JobHandler<String> handler = new JobHandler<>() {
            @Override
            public JobType jobType() { return JobType.GENERATE_REPORT; }
            @Override
            public Class<String> payloadType() { return String.class; }
            @Override
            public String execute(String payload, int attemptNumber) { return payload + ":" + attemptNumber; }
        };
        JobHandlerRegistry registry = new JobHandlerRegistry(List.of(handler));
        assertEquals("test:2", registry.execute(JobType.GENERATE_REPORT, "test", 2));
    }
}
