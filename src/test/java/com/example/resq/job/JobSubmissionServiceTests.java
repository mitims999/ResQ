package com.example.resq.job;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JobSubmissionServiceTests {
    private final JobRepository jobs = mock(JobRepository.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final SimpleTransactionStatus status = new SimpleTransactionStatus();
    private final JobSubmissionService service = new JobSubmissionService(jobs, JsonMapper.builder().build(), manager, 3);

    private void successfulInsert() {
        when(manager.getTransaction(any())).thenReturn(status);
        when(jobs.insertIfAbsent(any(), eq("GENERATE_REPORT"), anyString(), eq(3), nullable(String.class), nullable(String.class)))
                .thenReturn(1);
        when(jobs.findById(any())).thenAnswer(call -> Optional.of(JobFixtures.row(call.getArgument(0), JobStatus.PENDING, null)));
    }

    @Test
    void readsPersistedSnapshotAndCommitsBeforeReturning() {
        successfulInsert();
        var response = service.submit(JobFixtures.request("sales"), "daily-1");
        assertNotNull(response.id());
        var order = inOrder(manager, jobs);
        order.verify(manager).getTransaction(argThat(definition ->
                definition.getIsolationLevel() == TransactionDefinition.ISOLATION_READ_COMMITTED));
        order.verify(jobs).insertIfAbsent(eq(response.id()), eq("GENERATE_REPORT"),
                contains("\"reportName\":\"sales\""), eq(3), eq("daily-1"),
                eq(RequestFingerprint.of(JobFixtures.request("sales"))));
        order.verify(jobs).findById(response.id());
        order.verify(manager).commit(status);
        verify(manager, never()).rollback(any());
    }

    @Test
    void commitFailureCannotReturnAcceptance() {
        successfulInsert();
        var cause = new TransactionSystemException("PRIVATE_COMMIT_DETAIL");
        doThrow(cause).when(manager).commit(status);
        var failure = assertThrows(JobExceptions.Unavailable.class,
                () -> service.submit(JobFixtures.request("sales"), "k"));
        assertSame(cause, failure.getCause());
        assertFalse(failure.getMessage().contains("PRIVATE"));
    }

    @Test
    void unavailableRepositoryRollsBackAndReturnsSafeFailure() {
        when(manager.getTransaction(any())).thenReturn(status);
        var cause = new DataAccessResourceFailureException("PRIVATE_STORAGE_DETAIL");
        when(jobs.insertIfAbsent(any(), anyString(), anyString(), anyInt(), any(), any())).thenThrow(cause);
        var failure = assertThrows(JobExceptions.Unavailable.class,
                () -> service.submit(JobFixtures.request("sales"), "k"));
        assertSame(cause, failure.getCause());
        verify(manager).rollback(status);
        verify(manager, never()).commit(any());
    }

    @Test
    void transactionBeginFailureMakesNoRepositoryCalls() {
        when(manager.getTransaction(any())).thenThrow(new TransactionSystemException("PRIVATE"));
        assertThrows(JobExceptions.Unavailable.class, () -> service.submit(JobFixtures.request("sales"), null));
        verifyNoInteractions(jobs);
    }

    @Test
    void duplicateReturnsOriginalIdAndCurrentState() {
        when(manager.getTransaction(any())).thenReturn(status);
        UUID original = UUID.randomUUID();
        when(jobs.findByIdempotencyKey("k")).thenReturn(Optional.of(JobFixtures.row(original,
                JobStatus.RETRY_WAIT, RequestFingerprint.of(JobFixtures.request("sales")))));
        var response = service.submit(JobFixtures.request("sales"), "k");
        assertEquals(original, response.id());
        assertEquals(JobStatus.RETRY_WAIT, response.status());
        verify(manager).commit(status);
        verify(jobs, never()).findById(any());
    }

    @Test
    void conflictingDuplicateRollsBack() {
        when(manager.getTransaction(any())).thenReturn(status);
        when(jobs.findByIdempotencyKey("k")).thenReturn(Optional.of(JobFixtures.row(UUID.randomUUID(),
                JobStatus.PENDING, RequestFingerprint.of(JobFixtures.request("other")))));
        assertThrows(JobExceptions.Conflict.class, () -> service.submit(JobFixtures.request("sales"), "k"));
        verify(manager).rollback(status);
        verify(manager, never()).commit(any());
    }

    @Test
    void noKeyRequestsUseDistinctIdsAndNoFingerprint() {
        successfulInsert();
        var first = service.submit(JobFixtures.request("sales"), null);
        var second = service.submit(JobFixtures.request("sales"), null);
        assertNotEquals(first.id(), second.id());
        verify(jobs, times(2)).insertIfAbsent(any(), anyString(), anyString(), eq(3), isNull(), isNull());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "secret:value", "a,b", "a\n", "é"})
    void invalidKeysAreRejectedBeforeTransaction(String key) {
        assertThrows(JobExceptions.InvalidRequest.class, () -> service.submit(JobFixtures.request("sales"), key));
        verifyNoInteractions(manager, jobs);
    }

    @Test
    void keyLengthBoundaryAndMissingInputAreValidated() {
        assertThrows(JobExceptions.InvalidRequest.class, () -> service.submit(JobFixtures.request("sales"), "a".repeat(201)));
        assertThrows(JobExceptions.InvalidRequest.class, () -> service.submit(null, null));
        assertThrows(JobExceptions.InvalidRequest.class, () -> service.submit(new JobRequest(null, null), null));
        assertThrows(IllegalArgumentException.class, () -> new JobSubmissionService(jobs, JsonMapper.builder().build(), manager, 0));
        successfulInsert();
        service.submit(JobFixtures.request("sales"), "a".repeat(200));
    }

    @Test
    void absentReadbackAndUnexpectedInsertCannotInventAResponse() {
        when(manager.getTransaction(any())).thenReturn(status);
        when(jobs.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        assertThrows(JobExceptions.Unavailable.class, () -> service.submit(JobFixtures.request("sales"), "k"));
        assertThrows(JobExceptions.Unavailable.class, () -> service.submit(JobFixtures.request("sales"), null));
        when(jobs.insertIfAbsent(any(), anyString(), anyString(), anyInt(), any(), any())).thenReturn(1);
        when(jobs.findById(any())).thenReturn(Optional.empty());
        assertThrows(JobExceptions.Unavailable.class, () -> service.submit(JobFixtures.request("sales"), null));
    }

    @Test
    void ambientTransactionIsRejectedInsteadOfPrematureSuccess() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThrows(IllegalStateException.class, () -> service.submit(JobFixtures.request("sales"), null));
            verifyNoInteractions(manager, jobs);
        } finally {
            TransactionSynchronizationManager.clear();
        }
    }
}
