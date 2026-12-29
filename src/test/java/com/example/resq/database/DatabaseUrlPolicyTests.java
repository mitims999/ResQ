package com.example.resq.database;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Synthetic URLs only; no connection is opened. */
class DatabaseUrlPolicyTests {

    private static final String SAFE = "jdbc:postgresql://db.example.invalid:5432/postgres?sslmode=verify-full";

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(DatabaseUrlPolicy.class);

    @Test
    void acceptsAUrlThatDemandsVerifiedTls() {
        assertDoesNotThrow(() -> DatabaseUrlPolicy.requireVerifiedTls(SAFE));
        runner.withPropertyValues("spring.datasource.url=" + SAFE)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "jdbc:postgresql://private-host.invalid:5432/postgres",
            "jdbc:postgresql://private-host.invalid:5432/postgres?sslmode=require",
            "jdbc:postgresql://private-host.invalid:5432/postgres?sslmode=verify-full&sslfactory=x",
            "${DB_URL}"
    })
    void rejectsOtherUrlsWithoutRepeatingThem(String url) {
        var failure = assertThrows(IllegalArgumentException.class,
                () -> DatabaseUrlPolicy.requireVerifiedTls(url));
        assertFalse(failure.getMessage().contains("private-host"));
    }

    @Test
    void stopsStartupForAnUnsafeDatasourceOrMigrationUrl() {
        runner.withPropertyValues("spring.datasource.url=jdbc:postgresql://h.invalid:5432/postgres")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("spring.datasource.url=" + SAFE,
                        "spring.flyway.url=jdbc:postgresql://h.invalid:5432/postgres")
                .run(context -> assertThat(context).hasFailed());
    }
}
