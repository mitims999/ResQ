package com.example.resq.job;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JobQueryServiceTests {
    private final JobRepository jobs = mock(JobRepository.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final JobQueryService service = new JobQueryService(jobs, manager);

    @Test
    void readsInReadOnlyTransactionAndHidesStoredPrivateError() {
        var row = JobFixtures.row(UUID.randomUUID(), JobStatus.DEAD, null);
        ReflectionTestUtils.setField(row, "lastError", "PRIVATE_STORAGE_DETAIL");
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(jobs.findById(row.getId())).thenReturn(Optional.of(row));
        assertFalse(service.get(row.getId()).lastError().contains("PRIVATE"));
        verify(manager).getTransaction(argThat(definition -> definition.isReadOnly()));
    }

    @Test
    void missingJobAndBadPageInputsDoNotFabricateResults() {
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(jobs.findById(any())).thenReturn(Optional.empty());
        assertThrows(JobExceptions.NotFound.class, () -> service.get(UUID.randomUUID()));
        assertThrows(JobExceptions.InvalidRequest.class, () -> service.get(null));
        for (int[] input : new int[][]{{-1, 20}, {0, 0}, {0, 101}}) {
            assertThrows(JobExceptions.InvalidRequest.class, () -> service.list(null, input[0], input[1]));
        }
        verify(jobs, never()).findAll(any(Pageable.class));
    }

    @Test
    void listsWithStableSortOptionalFilterAndExplicitPageShape() {
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        var row = JobFixtures.row(UUID.randomUUID(), JobStatus.PENDING, null);
        when(jobs.findAll(any(Pageable.class))).thenAnswer(call -> new PageImpl<>(List.of(row), call.getArgument(0), 3));
        var page = service.list(null, 0, 2);
        assertEquals(3, page.totalItems());
        assertEquals(2, page.totalPages());
        assertEquals(1, page.items().size());
        assertThrows(UnsupportedOperationException.class, () -> page.items().clear());
        verify(jobs).findAll(argThat((Pageable p) -> p.getPageSize() == 2 && p.getSort().equals(
                Sort.by(Sort.Direction.DESC, "createdAt", "id"))));
        when(jobs.findByStatus(eq(JobStatus.DEAD), any())).thenAnswer(call -> new PageImpl<>(List.of(), call.getArgument(1), 0));
        assertEquals(0, service.list(JobStatus.DEAD, 1, 100).items().size());
        verify(jobs).findByStatus(eq(JobStatus.DEAD), any());
    }

    @Test
    void storageAndReadTransactionCompletionFailuresBecomeUnavailable() {
        var tx = new SimpleTransactionStatus();
        when(manager.getTransaction(any())).thenReturn(tx);
        when(jobs.findById(any())).thenThrow(new DataAccessResourceFailureException("PRIVATE"));
        assertThrows(JobExceptions.Unavailable.class, () -> service.get(UUID.randomUUID()));
        when(jobs.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        doThrow(new TransactionSystemException("PRIVATE")).when(manager).commit(tx);
        assertThrows(JobExceptions.Unavailable.class, () -> service.list(null, 0, 20));
    }
}
