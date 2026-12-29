package com.example.resq.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

import com.example.resq.attempts.JobAttemptRepository;
import com.example.resq.job.JobRepository;
import com.example.resq.job.JobStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LIVE test against the isolated resq_it schema. It writes and deletes rows there.
 * Not selected by the offline test command. Run only with the owner's authorization:
 * {@code mvn -Dtest=JobPersistenceIT test}, after docs/database/provision-roles.sql.
 * Failure output can name the database host, so do not share it unredacted.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class JobPersistenceIT {

    private static final String SCHEMA = "resq_it";
    private static final String APP_ROLE = "resq_it_app";
    private static final String MIGRATOR_ROLE = "resq_it_migrator";

    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry registry) {
        // Only RESQ_IT_* inputs are read; there is deliberately no fallback to DB_*.
        String url = required("RESQ_IT_DB_URL");
        DatabaseUrlPolicy.requireVerifiedTls(url);
        String user = required("RESQ_IT_DB_USERNAME");
        String password = required("RESQ_IT_DB_PASSWORD");
        String migrator = required("RESQ_IT_DB_MIGRATION_USERNAME");
        String migratorPassword = required("RESQ_IT_DB_MIGRATION_PASSWORD");

        // Refuse to migrate or delete anything unless both logins really are the test roles.
        requireRole(url, user, password, APP_ROLE);
        requireRole(url, migrator, migratorPassword, MIGRATOR_ROLE);

        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> password);
        registry.add("spring.flyway.user", () -> migrator);
        registry.add("spring.flyway.password", () -> migratorPassword);
        registry.add("spring.flyway.default-schema", () -> SCHEMA);
        registry.add("spring.flyway.schemas", () -> SCHEMA);
        registry.add("spring.flyway.placeholders.appRole", () -> APP_ROLE);
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
    }

    @Autowired
    private JobRepository jobs;

    @Autowired
    private JobAttemptRepository attempts;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void deleteTestRows() throws SQLException {
        try (var connection = open(required("RESQ_IT_DB_URL"), required("RESQ_IT_DB_MIGRATION_USERNAME"),
                required("RESQ_IT_DB_MIGRATION_PASSWORD"));
             var statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM resq_it.job_attempts");
            statement.executeUpdate("DELETE FROM resq_it.jobs");
        }
    }

    @Test
    void committedJobCanBeReadBack() {
        UUID id = UUID.randomUUID();
        assertEquals(1, insert(id, "key-1"));

        var job = jobs.findById(id).orElseThrow();
        assertEquals(JobStatus.PENDING, job.getStatus());
        assertEquals(0, job.getAttemptCount());
        assertEquals(3, job.getMaxAttempts());
        assertTrue(job.getPayload().contains("sales"));
        assertEquals(job.getCreatedAt(), job.getNextRunAt());
        assertTrue(attempts.findByJobIdOrderByAttemptNumber(id).isEmpty());
    }

    @Test
    void duplicateKeyInsertsNothingAndJobsWithoutKeysDoNotCollide() {
        UUID first = UUID.randomUUID();
        assertEquals(1, insert(first, "key-1"));
        assertEquals(0, insert(UUID.randomUUID(), "key-1"));
        assertEquals(first, jobs.findByIdempotencyKey("key-1").orElseThrow().getId());
        assertEquals(1, insert(UUID.randomUUID(), null));
        assertEquals(1, insert(UUID.randomUUID(), null));
        assertEquals(3, jobs.count());
    }

    @Test
    void rolledBackInsertLeavesNoRow() {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> {
            jobs.insertIfAbsent(id, "GENERATE_REPORT", "{}", 3, null, null);
            status.setRollbackOnly();
        });
        assertTrue(jobs.findById(id).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE resq_it.jobs SET status = 'UNKNOWN'",
            "UPDATE resq_it.jobs SET status = 'PROCESSING'",
            "UPDATE resq_it.jobs SET status = 'COMPLETED'",
            "UPDATE resq_it.jobs SET attempt_count = 4, lifetime_attempts = 4",
            "UPDATE resq_it.jobs SET payload = CAST('[]' AS jsonb)",
            "UPDATE resq_it.jobs SET request_fingerprint = NULL",
            "INSERT INTO resq_it.job_attempts (job_id, attempt_number, claim_version) "
                    + "VALUES (gen_random_uuid(), 1, 1)",
            "DELETE FROM resq_it.jobs"
    })
    void databaseRejectsInvalidRowsAndAppRoleDeletes(String sql) {
        insert(UUID.randomUUID(), "key-1");
        assertThrows(DataAccessException.class, () -> jdbc.execute(sql));
    }

    @Test
    void attemptNumbersAreUniquePerJob() {
        UUID id = UUID.randomUUID();
        insert(id, null);
        String sql = "INSERT INTO resq_it.job_attempts (job_id, attempt_number, claim_version) VALUES (?, 1, 1)";
        jdbc.update(sql, id);
        assertThrows(DataAccessException.class, () -> jdbc.update(sql, id));
        assertEquals(1, attempts.findByJobIdOrderByAttemptNumber(id).size());
    }

    private int insert(UUID id, String key) {
        return transactions.execute(status -> jobs.insertIfAbsent(id, "GENERATE_REPORT",
                "{\"reportName\":\"sales\"}", 3, key, key == null ? null : "v1:test"));
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required for the live persistence test");
        }
        return value;
    }

    private static Connection open(String url, String user, String password) throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    private static void requireRole(String url, String user, String password, String role) {
        try (var connection = open(url, user, password);
             var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT current_user")) {
            if (!result.next() || !role.equals(result.getString(1))) {
                throw new IllegalStateException("Test login must be the role " + role);
            }
        } catch (SQLException failure) {
            // The cause is omitted because driver messages can include connection details.
            throw new IllegalStateException("Could not verify the test role " + role);
        }
    }
}
