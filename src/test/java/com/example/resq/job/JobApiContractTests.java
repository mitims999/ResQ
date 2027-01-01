package com.example.resq.job;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;

import com.example.resq.common.ApiExceptionHandler;
import com.example.resq.config.ApiJsonConfig;
import jakarta.validation.Valid;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import com.example.resq.execution.ReportPayload.SimulationMode;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Isolated validation harness; production JobController is covered separately by JobControllerTests. */
@WebMvcTest(controllers = JobApiContractTests.ContractController.class)
@Import({ApiExceptionHandler.class, ApiJsonConfig.class, JobApiContractTests.ContractController.class})
class JobApiContractTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApplicationContext context;

    @Autowired
    private ContractController controller;

    @ParameterizedTest
    @EnumSource(SimulationMode.class)
    void validRequestBindsAndReusesDomainNormalization(SimulationMode mode) throws Exception {
        mvc.perform(post("/__contract/jobs").contentType(MediaType.APPLICATION_JSON)
                        .content(request("GENERATE_REPORT", "  monthly-sales  ", "CSV", mode.name())))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        assertEquals(JobType.GENERATE_REPORT, controller.lastRequest.jobType());
        assertEquals("monthly-sales", controller.lastRequest.payload().reportName());
        assertEquals(mode, controller.lastRequest.payload().simulateFailure());
    }

    @ParameterizedTest
    @MethodSource("missingFields")
    void missingRequiredFieldsHaveSafeFieldErrors(String json, String field) throws Exception {
        mvc.perform(post("/__contract/jobs").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[*].field", hasItem(field)));
    }

    static Stream<Arguments> missingFields() {
        String payload = "{\"reportName\":\"sales\",\"format\":\"CSV\",\"simulateFailure\":\"NONE\"}";
        return Stream.of(
                Arguments.of("{\"payload\":" + payload + "}", "jobType"),
                Arguments.of("{\"jobType\":null,\"payload\":" + payload + "}", "jobType"),
                Arguments.of("{\"jobType\":\"GENERATE_REPORT\"}", "payload"),
                Arguments.of("{\"jobType\":\"GENERATE_REPORT\",\"payload\":null}", "payload"));
    }

    @Test
    void emptyObjectReportsBothMissingFieldsInStableOrder() throws Exception {
        mvc.perform(post("/__contract/jobs").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", contains("jobType", "payload")))
                .andExpect(jsonPath("$.errors[0].message").value("jobType is required"))
                .andExpect(jsonPath("$.errors[1].message").value("payload is required"));
    }

    @ParameterizedTest
    @MethodSource("invalidPayloads")
    void domainPayloadRulesProduceFieldErrorsWithoutRepeatingRulesInDto(String payload, String field)
            throws Exception {
        mvc.perform(post("/__contract/jobs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobType\":\"GENERATE_REPORT\",\"payload\":" + payload + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("payload." + field))
                .andExpect(jsonPath("$.errors[0].message", not(emptyOrNullString())));
    }

    static Stream<Arguments> invalidPayloads() {
        return Stream.of(
                Arguments.of("{}", "reportName"),
                Arguments.of("{\"reportName\":null}", "reportName"),
                Arguments.of("{\"reportName\":\"  \"}", "reportName"),
                Arguments.of("{\"reportName\":\"" + "a".repeat(101) + "\"}", "reportName"),
                Arguments.of("{\"reportName\":\"sales\\nreport\"}", "reportName"),
                Arguments.of("{\"reportName\":\"sales\"}", "format"),
                Arguments.of("{\"reportName\":\"sales\",\"format\":null}", "format"),
                Arguments.of("{\"reportName\":\"sales\",\"format\":\"PDF\"}", "format"),
                Arguments.of("{\"reportName\":\"sales\",\"format\":\"CSV\"}", "simulateFailure"),
                Arguments.of("{\"reportName\":\"sales\",\"format\":\"CSV\",\"simulateFailure\":null}", "simulateFailure"));
    }

    @ParameterizedTest
    @MethodSource("unsupportedTypes")
    void unsupportedJobTypesDoNotLeakRejectedValues(String json) throws Exception {
        mvc.perform(post("/__contract/jobs").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("jobType"))
                .andExpect(jsonPath("$.errors[0].message").value("Supported jobType: GENERATE_REPORT"))
                .andExpect(content().string(not(containsString("DO_NOT_REFLECT"))));
    }

    static Stream<String> unsupportedTypes() {
        String payload = ",\"payload\":{\"reportName\":\"sales\",\"format\":\"CSV\",\"simulateFailure\":\"NONE\"}}";
        return Stream.of("\"DO_NOT_REFLECT\"", "\"generate_report\"", "0", "99")
                .map(type -> "{\"jobType\":" + type + payload);
    }

    @ParameterizedTest
    @MethodSource("invalidSimulationModes")
    void invalidSimulationModeHasASafeMessage(String mode) throws Exception {
        mvc.perform(post("/__contract/jobs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobType\":\"GENERATE_REPORT\",\"payload\":{\"reportName\":\"sales\","
                                + "\"format\":\"CSV\",\"simulateFailure\":" + mode + "}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("payload.simulateFailure"))
                .andExpect(content().string(not(containsString("DO_NOT_REFLECT"))));
    }

    static Stream<String> invalidSimulationModes() {
        return Stream.of("\"DO_NOT_REFLECT\"", "0");
    }

    @ParameterizedTest
    @MethodSource("malformedBodies")
    void malformedBodiesHaveConsistentSanitizedJson(String body) throws Exception {
        var response = mvc.perform(post("/__contract/jobs").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_JSON"))
                .andExpect(jsonPath("$.errors").isArray())
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(jsonPath("$.exception").doesNotExist())
                .andExpect(content().string(not(containsString("DO_NOT_REFLECT"))))
                .andReturn().getResponse();
        var json = tools.jackson.databind.json.JsonMapper.builder().build().readTree(response.getContentAsString());
        assertDoesNotThrow(() -> Instant.parse(json.path("timestamp").asString()));
        assertEquals(400, json.path("status").asInt());
    }

    static Stream<String> malformedBodies() {
        return Stream.of("", "null", "[]", "{\"DO_NOT_REFLECT\":", "{\"jobType\":{\"DO_NOT_REFLECT\":1}}",
                "{\"jobType\":\"GENERATE_REPORT\",\"payload\":[]}",
                "{\"jobType\":\"GENERATE_REPORT\",\"payload\":{\"reportName\":123,\"format\":\"CSV\",\"simulateFailure\":\"NONE\"}}",
                "{\"jobType\":\"GENERATE_REPORT\",\"payload\":{\"reportName\":1.25,\"format\":\"CSV\",\"simulateFailure\":\"NONE\"}}",
                "{\"jobType\":\"GENERATE_REPORT\",\"payload\":{\"reportName\":true,\"format\":\"CSV\",\"simulateFailure\":\"NONE\"}}");
    }

    @Test
    void unsupportedMediaTypeAndMethodKeepTheirHttpStatuses() throws Exception {
        mvc.perform(post("/__contract/jobs").contentType(MediaType.TEXT_PLAIN).content("DO_NOT_REFLECT"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("HTTP_415"));
        mvc.perform(put("/__contract/jobs").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", containsString("POST")))
                .andExpect(jsonPath("$.code").value("HTTP_405"));
    }

    @Test
    void unexpectedErrorsNeverExposeInternalMessagesOrRequestSecrets() throws Exception {
        mvc.perform(get("/__contract/failure").header("Authorization", "Bearer DO_NOT_REFLECT"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andExpect(jsonPath("$.errors").isEmpty())
                .andExpect(content().string(not(containsString("DO_NOT_REFLECT"))));
    }

    @Test
    void responseFixtureSerializesTheDocumentedSnapshotShape() throws Exception {
        mvc.perform(get("/__contract/response"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("6a7f6b24-6f72-4b9c-9a10-7a8f4a65b21a"))
                .andExpect(jsonPath("$.jobType").value("GENERATE_REPORT"))
                .andExpect(jsonPath("$.status").value("RETRY_WAIT"))
                .andExpect(jsonPath("$.attemptCount").value(1))
                .andExpect(jsonPath("$.maxAttempts").value(3))
                .andExpect(jsonPath("$.createdAt").value("2026-11-03T10:00:00Z"))
                .andExpect(jsonPath("$.nextRunAt").value("2026-11-03T10:00:01Z"))
                .andExpect(jsonPath("$.lastError").value("Simulated temporary dependency failure"))
                .andExpect(jsonPath("$.completedAt").doesNotExist())
                .andExpect(jsonPath("$.payload").doesNotExist());
    }

    @Test
    void isolatedContractSliceHasNoProductionRouteOrDatabase() throws Exception {
        mvc.perform(post("/api/v1/jobs").contentType(MediaType.APPLICATION_JSON)
                        .content(request("GENERATE_REPORT", "sales", "CSV", "NONE")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("HTTP_404"));
        assertFalse(context.containsBean("dataSource"));
        assertFalse(context.containsBean("entityManagerFactory"));
        assertFalse(context.containsBean("flyway"));
    }

    private static String request(String type, String name, String format, String mode) {
        return "{\"jobType\":\"" + type + "\",\"payload\":{\"reportName\":\"" + name
                + "\",\"format\":\"" + format + "\",\"simulateFailure\":\"" + mode + "\"}}";
    }

    @RestController
    @TestComponent
    static class ContractController {
        private JobRequest lastRequest;

        @PostMapping(value = "/__contract/jobs", consumes = MediaType.APPLICATION_JSON_VALUE)
        ResponseEntity<Void> validateOnly(@Valid @RequestBody JobRequest request) {
            lastRequest = request;
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/__contract/failure")
        void fail() {
            throw new IllegalStateException("DO_NOT_REFLECT internal diagnostic");
        }

        @GetMapping("/__contract/response")
        JobResponse fixtureOnly() {
            Instant created = Instant.parse("2026-11-03T10:00:00Z");
            return new JobResponse(UUID.fromString("6a7f6b24-6f72-4b9c-9a10-7a8f4a65b21a"),
                    JobType.GENERATE_REPORT, JobStatus.RETRY_WAIT, 1, 3, created, created,
                    created.plusSeconds(1), null, "Simulated temporary dependency failure");
        }
    }
}
