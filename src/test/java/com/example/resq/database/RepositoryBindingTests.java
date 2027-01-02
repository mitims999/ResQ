package com.example.resq.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import com.example.resq.job.JobRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

/**
 * Records what Hibernate binds for the native insert, using a mocked JDBC connection. A null bound as
 * a binary type would reach PostgreSQL as bytea, which cannot be cast to varchar.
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
@Import(RepositoryBindingTests.MockJdbc.class)
class RepositoryBindingTests {

    private static final PreparedStatement STATEMENT = mock(PreparedStatement.class);

    @TestConfiguration(proxyBeanMethods = false)
    static class MockJdbc {
        @Bean
        DataSource dataSource() throws SQLException {
            Connection connection = mock(Connection.class);
            when(connection.getAutoCommit()).thenReturn(true);
            when(connection.prepareStatement(anyString())).thenReturn(STATEMENT);
            when(STATEMENT.executeUpdate()).thenReturn(1);
            DataSource dataSource = mock(DataSource.class);
            when(dataSource.getConnection()).thenReturn(connection);
            return dataSource;
        }
    }

    @Autowired
    private JobRepository jobs;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void omittedIdempotencyKeyIsNotBoundAsBinary() {
        transactions.executeWithoutResult(status ->
                jobs.insertIfAbsent(UUID.randomUUID(), "GENERATE_REPORT", "{}", 3, null, null));

        var bindings = mockingDetails(STATEMENT).getInvocations().stream()
                .filter(invocation -> invocation.getMethod().getName().startsWith("set"))
                .filter(invocation -> invocation.getRawArguments().length > 1)
                .toList();
        // Parameters 5 and 6 are the key and fingerprint.
        var nullable = bindings.stream()
                .filter(invocation -> List.of(5, 6).contains((Integer) invocation.getArgument(0)))
                .toList();

        assertThat(nullable).as("all bindings: %s", bindings).hasSize(2).allSatisfy(invocation -> {
            assertThat(invocation.getMethod().getName()).isEqualTo("setNull");
            assertThat((Integer) invocation.getArgument(1))
                    .as("JDBC type in %s", invocation)
                    .isNotIn(Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY, Types.BLOB);
        });
    }
}
