package com.example.resq.job;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobRepository extends JpaRepository<JobEntity, UUID> {

    /**
     * Inserts a PENDING job. Returns 0, without failing the transaction, when the idempotency key
     * already exists. The caller owns the transaction. {h-schema} is Hibernate's default schema.
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO {h-schema}jobs
                (id, job_type, payload, status, max_attempts, idempotency_key, request_fingerprint)
            VALUES
                (:id, :jobType, CAST(:payload AS jsonb), 'PENDING', :maxAttempts,
                 CAST(:idempotencyKey AS varchar), CAST(:requestFingerprint AS varchar))
            ON CONFLICT (idempotency_key) WHERE idempotency_key IS NOT NULL DO NOTHING
            """)
    int insertIfAbsent(@Param("id") UUID id,
                       @Param("jobType") String jobType,
                       @Param("payload") String payload,
                       @Param("maxAttempts") int maxAttempts,
                       @Param("idempotencyKey") String idempotencyKey,
                       @Param("requestFingerprint") String requestFingerprint);

    Optional<JobEntity> findByIdempotencyKey(String idempotencyKey);

    Page<JobEntity> findByStatus(JobStatus status, Pageable pageable);
}
