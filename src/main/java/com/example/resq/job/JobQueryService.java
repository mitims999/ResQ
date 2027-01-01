package com.example.resq.job;

import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class JobQueryService {
    private final JobRepository jobs;
    private final TransactionTemplate transaction;

    public JobQueryService(JobRepository jobs, PlatformTransactionManager manager) {
        this.jobs = jobs;
        transaction = new TransactionTemplate(manager);
        transaction.setReadOnly(true);
    }

    public JobResponse get(UUID id) {
        if (id == null) { throw new JobExceptions.InvalidRequest("Job ID is required"); }
        try {
            return transaction.execute(status -> JobResponse.from(jobs.findById(id)
                    .orElseThrow(JobExceptions.NotFound::new)));
        } catch (DataAccessException | TransactionException failure) {
            throw new JobExceptions.Unavailable(failure);
        }
    }

    public JobPageResponse list(JobStatus filter, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new JobExceptions.InvalidRequest("page must be nonnegative and size must be between 1 and 100");
        }
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        try {
            return transaction.execute(status -> {
                var result = filter == null ? jobs.findAll(pageable) : jobs.findByStatus(filter, pageable);
                return new JobPageResponse(result.getContent().stream().map(JobResponse::from).toList(),
                        page, size, result.getTotalElements(), result.getTotalPages());
            });
        } catch (DataAccessException | TransactionException failure) {
            throw new JobExceptions.Unavailable(failure);
        }
    }
}
