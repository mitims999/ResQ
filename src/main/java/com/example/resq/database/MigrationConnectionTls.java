package com.example.resq.database;

import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

/**
 * Flyway logs in as its own user, so Spring Boot gives it a separate {@link SimpleDriverDataSource}
 * that does not inherit Hikari's driver properties. Without this, the migration connection would fall
 * back to pgJDBC's default factory and look for a certificate file.
 */
@Configuration(proxyBeanMethods = false)
public class MigrationConnectionTls {

    @Bean
    FlywayConfigurationCustomizer verifiedMigrationConnection() {
        return configuration -> {
            if (configuration.getDataSource() instanceof SimpleDriverDataSource migration) {
                migration.setConnectionProperties(DatabaseTls.properties());
            }
        };
    }
}
