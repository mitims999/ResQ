package com.example.resq.database;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import com.example.resq.attempts.JobAttemptEntity;
import com.example.resq.job.JobEntity;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Offline drift check between entity column names and the V1 migration text. It does not execute
 * SQL or check types; JobPersistenceIT covers those against PostgreSQL.
 */
class SchemaMappingTests {

    @Test
    void entityColumnsMatchTheMigration() throws IOException {
        String sql = new ClassPathResource("db/migration/V1__create_jobs_and_attempts.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .build();
        try {
            Metadata metadata = new MetadataSources(registry)
                    .addAnnotatedClass(JobEntity.class)
                    .addAnnotatedClass(JobAttemptEntity.class)
                    .buildMetadata();
            for (var entity : metadata.getEntityBindings()) {
                var table = entity.getTable();
                Set<String> mapped = new TreeSet<>();
                table.getColumns().forEach(column -> mapped.add(column.getName()));
                assertEquals(declaredColumns(sql, table.getName()), mapped, table.getName());
            }
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }

    private static Set<String> declaredColumns(String sql, String table) {
        var body = Pattern.compile("CREATE TABLE " + table + " \\((.*?)\\R\\);", Pattern.DOTALL).matcher(sql);
        assertTrue(body.find(), "no CREATE TABLE for " + table);
        Set<String> columns = new TreeSet<>();
        var column = Pattern.compile("(?m)^\\s{4}([a-z_]+)\\s+[A-Z]").matcher(body.group(1));
        while (column.find()) {
            columns.add(column.group(1));
        }
        return columns;
    }
}
