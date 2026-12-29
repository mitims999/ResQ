package com.example.resq.database;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Stops startup, before any connection is opened, unless the database URL itself demands verified
 * TLS. Flyway connects with its own user and does not receive Hikari's driver properties.
 */
@Configuration(proxyBeanMethods = false)
public class DatabaseUrlPolicy {

    @Bean
    static BeanFactoryPostProcessor verifiedDatabaseUrl(Environment environment) {
        return beanFactory -> {
            requireVerifiedTls(environment.getProperty("spring.datasource.url"));
            String migrationUrl = environment.getProperty("spring.flyway.url");
            if (migrationUrl != null) {
                requireVerifiedTls(migrationUrl);
            }
        };
    }

    /** Messages never contain the URL. */
    static void requireVerifiedTls(String url) {
        DatabaseConnectionCheck.validateUrl(url);
        if (!url.endsWith("?sslmode=verify-full")) {
            throw new IllegalArgumentException("DB_URL must end with ?sslmode=verify-full");
        }
    }
}
