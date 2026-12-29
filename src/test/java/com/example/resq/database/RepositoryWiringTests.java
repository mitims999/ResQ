package com.example.resq.database;

import com.example.resq.attempts.JobAttemptRepository;
import com.example.resq.job.JobRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Starts the application with no reachable database: migrations and schema validation are off and
 * Hibernate reads no JDBC metadata. Checks bean wiring and derived query names only, not SQL.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.datasource.url=jdbc:postgresql://db.example.invalid:5432/postgres?sslmode=verify-full",
        "spring.datasource.username=unused",
        "spring.datasource.password=unused",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
        "spring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false"
})
class RepositoryWiringTests {

    @Autowired
    private JobRepository jobs;

    @Autowired
    private JobAttemptRepository attempts;

    @Test
    void repositoriesAreCreated() {
        assertNotNull(jobs);
        assertNotNull(attempts);
    }
}
