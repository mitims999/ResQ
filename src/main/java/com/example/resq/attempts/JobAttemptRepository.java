package com.example.resq.attempts;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface JobAttemptRepository extends JpaRepository<JobAttemptEntity, Long> {

    List<JobAttemptEntity> findByJobIdOrderByAttemptNumber(UUID jobId);
}
