package com.example.resq.job;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.example.resq.common.ApiExceptionHandler;
import com.example.resq.config.ApiJsonConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real controller/services/transaction template; only repository and transaction manager are mocked. */
@WebMvcTest(JobController.class)
@Import({JobSubmissionService.class, JobQueryService.class, ApiExceptionHandler.class, ApiJsonConfig.class})
class JobControllerTests {
    private static final String BODY = """
            {"jobType":"GENERATE_REPORT","payload":{"reportName":"sales","format":"CSV","simulateFailure":"NONE"}}
            """;
    @Autowired private MockMvc mvc;
    @MockitoBean private JobRepository jobs;
    @MockitoBean private PlatformTransactionManager manager;

    @BeforeEach
    void transactions() {
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
    }

    private void successfulInsert() {
        when(jobs.insertIfAbsent(any(), anyString(), anyString(), anyInt(), any(), any())).thenReturn(1);
        when(jobs.findById(any())).thenAnswer(call -> Optional.of(JobFixtures.row(call.getArgument(0), JobStatus.PENDING, null)));
    }

    @Test
    void acceptsOnlyAfterPersistedReadAndCommitAndIncludesLocation() throws Exception {
        successfulInsert();
        mvc.perform(post("/api/v1/jobs").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "k").content(BODY))
                .andExpect(status().isAccepted()).andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/v1/jobs/")))
                .andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.createdAt").value("2026-12-30T00:00:00Z"))
                .andExpect(jsonPath("$.payload").doesNotExist()).andExpect(jsonPath("$.requestFingerprint").doesNotExist());
        verify(manager).commit(any());
    }

    @Test
    void duplicateReturnsOriginalWhileDifferentContentConflicts() throws Exception {
        UUID original = UUID.randomUUID();
        when(jobs.findByIdempotencyKey("k")).thenReturn(Optional.of(JobFixtures.row(original, JobStatus.RETRY_WAIT,
                RequestFingerprint.of(JobFixtures.request("sales")))));
        mvc.perform(post("/api/v1/jobs").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "k").content(BODY))
                .andExpect(status().isAccepted()).andExpect(header().string("Location", "/api/v1/jobs/" + original))
                .andExpect(jsonPath("$.id").value(original.toString())).andExpect(jsonPath("$.status").value("RETRY_WAIT"));
        mvc.perform(post("/api/v1/jobs").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "k")
                        .content(BODY.replace("sales", "other")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_CONFLICT"));
    }

    @Test
    void commitFailureAndRepositoryOutageNeverReturn202OrLeakDetails() throws Exception {
        successfulInsert();
        doThrow(new TransactionSystemException("PRIVATE_COMMIT_DETAIL")).when(manager).commit(any());
        mvc.perform(post("/api/v1/jobs").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(header().doesNotExist("Location")).andExpect(content().string(not(containsString("PRIVATE"))));
        when(jobs.findById(any())).thenThrow(new DataAccessResourceFailureException("PRIVATE_STORAGE_DETAIL"));
        mvc.perform(get("/api/v1/jobs/" + UUID.randomUUID())).andExpect(status().isServiceUnavailable())
                .andExpect(content().string(not(containsString("PRIVATE"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "[]", "null", "{bad", "{\"jobType\":0}",
            "{\"jobType\":\"OTHER\",\"payload\":{}}", "{\"jobType\":\"GENERATE_REPORT\",\"payload\":null}"})
    void invalidBodiesAre400BeforePersistence(String body) throws Exception {
        mvc.perform(post("/api/v1/jobs").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isArray());
        verifyNoInteractions(jobs);
    }

    @Test
    void invalidKeyAndListingInputsAre400() throws Exception {
        mvc.perform(post("/api/v1/jobs").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "PRIVATE:key")
                        .content(BODY)).andExpect(status().isBadRequest()).andExpect(content().string(not(containsString("PRIVATE"))));
        for (String query : List.of("?page=-1", "?size=0", "?size=101", "?size=x", "?status=UNKNOWN", "?page=2147483648")) {
            mvc.perform(get("/api/v1/jobs" + query)).andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/v1/jobs/not-a-uuid")).andExpect(status().isBadRequest());
        verifyNoInteractions(jobs);
    }

    @Test
    void getAndListUseStablePublicShapeAnd404IsConsistent() throws Exception {
        UUID id = UUID.randomUUID();
        var row = JobFixtures.row(id, JobStatus.PENDING, null);
        when(jobs.findById(id)).thenReturn(Optional.of(row));
        mvc.perform(get("/api/v1/jobs/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id.toString()));
        mvc.perform(get("/api/v1/jobs/" + UUID.randomUUID())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("JOB_NOT_FOUND"));
        when(jobs.findAll(any(Pageable.class))).thenAnswer(call -> new PageImpl<>(List.of(row), call.getArgument(0), 1));
        mvc.perform(get("/api/v1/jobs")).andExpect(status().isOk()).andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id.toString()));
        when(jobs.findByStatus(eq(JobStatus.DEAD), any())).thenAnswer(call -> new PageImpl<>(List.of(), call.getArgument(1), 0));
        mvc.perform(get("/api/v1/jobs?status=DEAD&page=1&size=5")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty()).andExpect(jsonPath("$.size").value(5));
    }
}
