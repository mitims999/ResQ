package com.example.resq.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Properties;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DatabaseConnectionCheckTests {

    @Test
    void acceptsCredentialFreeSessionPoolerUrl() {
        String url = "jdbc:postgresql://pooler.example.invalid:5432/postgres";
        assertEquals(url, DatabaseConnectionCheck.validateUrl(url));
    }

    @Test
    void acceptsExplicitVerifyFullWithoutWeakeningPropertyDefaults() {
        String url = "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=verify-full";
        assertEquals(url, DatabaseConnectionCheck.validateUrl(url));
        assertEquals("verify-full", DatabaseConnectionCheck.connectionProperties(
                "test-only-user", "test-only-password").getProperty("sslmode"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "postgresql://pooler.example.invalid:5432/postgres",
            "jdbc:postgresql://pooler.example.invalid/postgres",
            "jdbc:postgresql://pooler.example.invalid:6543/postgres",
            "jdbc:postgresql://pooler.example.invalid:5432/",
            "jdbc:postgresql://user:placeholder@pooler.example.invalid:5432/postgres",
            "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=disable",
            "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=require",
            "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=prefer",
            "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=verify-ca",
            "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=verify-full&sslmode=disable",
            "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=verify-full&sslfactory=placeholder",
            "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=verify-full&user=placeholder",
            "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=verify-full&password=placeholder",
            "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode%3Dverify-full",
            "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=verify-full%26sslmode=disable",
            "jdbc:postgresql://pooler.example.invalid:5432/postgres#fragment",
            "jdbc:postgresql://pooler.example.invalid:5432/postgres?password=placeholder",
            "jdbc:postgresql://bad host:5432/postgres"
    })
    void rejectsUnsafeOrUnsupportedUrlsWithoutEchoingInput(String url) {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> DatabaseConnectionCheck.validateUrl(url));
        assertFalse(failure.getMessage().contains("placeholder"));
        assertFalse(failure.getMessage().contains("pooler.example.invalid"));
        // Malformed URI details are retained internally, never included in public output.
        assertFalse(DatabaseConnectionFailure.from(failure).getMessage().contains("pooler.example.invalid"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void rejectsMissingUsernameOrPassword(String missing) {
        assertThrows(IllegalArgumentException.class,
                () -> DatabaseConnectionCheck.connectionProperties(missing, "test-only-password"));
        assertThrows(IllegalArgumentException.class,
                () -> DatabaseConnectionCheck.connectionProperties("test-only-user", missing));
    }

    @Test
    void usesVerifiedTlsSeparateCredentialsAndBoundedReadOnlyConnection() {
        var properties = DatabaseConnectionCheck.connectionProperties("test-only-user", "test-only-password");
        assertEquals("test-only-user", properties.getProperty("user"));
        assertEquals("test-only-password", properties.getProperty("password"));
        assertEquals("verify-full", properties.getProperty("sslmode"));
        assertEquals("org.postgresql.ssl.LibPQFactory", properties.getProperty("sslfactory"));
        assertNull(properties.getProperty("sslrootcert")); // Use the driver's standard path, not JVM trust.
        assertNull(properties.getProperty("sslhostnameverifier")); // Preserve the driver's hostname verifier.
        assertEquals("true", properties.getProperty("readOnly"));
        assertEquals("transaction", properties.getProperty("readOnlyMode"));
        assertEquals("false", properties.getProperty("logServerErrorDetail"));
        assertEquals("10", properties.getProperty("connectTimeout"));
        assertEquals("10", properties.getProperty("socketTimeout"));
        assertEquals("15", properties.getProperty("loginTimeout"));
    }

    @Test
    void normalApplicationAndDiagnosticUseSameVerifiedPemTrustConfiguration() {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        var config = yaml.getObject();
        assertNotNull(config);
        var diagnostic = DatabaseConnectionCheck.connectionProperties("test-only-user", "test-only-password");
        String prefix = "spring.datasource.hikari.data-source-properties.";
        assertEquals("verify-full", config.getProperty(prefix + "sslmode"));
        assertEquals(diagnostic.getProperty("sslfactory"), config.getProperty(prefix + "sslfactory"));
        assertEquals("org.postgresql.ssl.LibPQFactory", config.getProperty(prefix + "sslfactory"));
        assertNull(config.getProperty(prefix + "sslrootcert"));
        assertNull(config.getProperty(prefix + "sslhostnameverifier"));
        // Reading public YAML/creating Properties does not instantiate any SSL factory or read CA files.
    }

    @Test
    @SuppressWarnings("unchecked")
    void readsExactEnvironmentKeysOpensJdbcAndClosesConnection() throws Exception {
        String url = "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=verify-full";
        Function<String, String> environment = mock(Function.class);
        when(environment.apply("DB_URL")).thenReturn(url);
        when(environment.apply("DB_USERNAME")).thenReturn("test-only-user");
        when(environment.apply("DB_PASSWORD")).thenReturn("test-only-password");
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet result = mock(ResultSet.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT 1")).thenReturn(result);
        when(result.next()).thenReturn(true, false);
        when(result.getInt(1)).thenReturn(1);

        try (var jdbc = mockStatic(DriverManager.class)) {
            jdbc.when(() -> DriverManager.getConnection(eq(url), any(Properties.class))).thenReturn(connection);
            DatabaseConnectionCheck.check(environment);
            jdbc.verify(() -> DriverManager.getConnection(eq(url), argThat(properties ->
                    "test-only-user".equals(properties.getProperty("user"))
                    && "test-only-password".equals(properties.getProperty("password"))
                    && "verify-full".equals(properties.getProperty("sslmode"))
                    && "org.postgresql.ssl.LibPQFactory".equals(properties.getProperty("sslfactory")))));
            jdbc.verifyNoMoreInteractions();
        }
        verify(environment).apply("DB_URL");
        verify(environment).apply("DB_USERNAME");
        verify(environment).apply("DB_PASSWORD");
        verifyNoMoreInteractions(environment);
        verify(connection).setReadOnly(true);
        verify(connection).setAutoCommit(false);
        verify(statement).executeQuery("SELECT 1");
        verify(connection).rollback();
        verify(connection).close();
        verify(connection, never()).commit();
    }

    @Test
    void invalidConfigurationIsRejectedBeforeAnyJdbcCall() {
        try (var jdbc = mockStatic(DriverManager.class)) {
            var failure = assertThrows(IllegalArgumentException.class, () -> DatabaseConnectionCheck.check(
                    Map.of("DB_URL", "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=require",
                            "DB_USERNAME", "test-only-user", "DB_PASSWORD", "test-only-password")::get));
            assertEquals(DatabaseConnectionFailure.Category.INVALID_JDBC_CONFIGURATION,
                    DatabaseConnectionFailure.from(failure).category());
            jdbc.verifyNoInteractions();
        }
    }

    @Test
    void connectionFailureRetainsTlsClassificationRatherThanConfiguration() throws Exception {
        var handshake = new javax.net.ssl.SSLHandshakeException("synthetic private detail");
        var original = new SQLException("synthetic private detail", "08006", handshake);
        try (var jdbc = mockStatic(DriverManager.class)) {
            jdbc.when(() -> DriverManager.getConnection(anyString(), any(Properties.class))).thenThrow(original);
            var thrown = assertThrows(SQLException.class, () -> DatabaseConnectionCheck.check(
                    Map.of("DB_URL", "jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=verify-full",
                            "DB_USERNAME", "test-only-user", "DB_PASSWORD", "test-only-password")::get));
            assertSame(original, thrown);
            assertEquals(DatabaseConnectionFailure.Category.TLS_VERIFICATION_FAILURE,
                    DatabaseConnectionFailure.from(thrown).category());
        }
    }

    @Test
    void runtimeDriverIsDiscoverableWithoutOpeningConnection() throws Exception {
        var driver = DriverManager.getDriver("jdbc:postgresql://pooler.example.invalid:5432/postgres?sslmode=verify-full");
        assertEquals("org.postgresql.Driver", driver.getClass().getName());
    }

    @Test
    void verifiesOneResultInReadOnlyTransactionAndClosesQueryResources() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet result = mock(ResultSet.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT 1")).thenReturn(result);
        when(result.next()).thenReturn(true, false);
        when(result.getInt(1)).thenReturn(1);

        DatabaseConnectionCheck.verify(connection);

        var order = inOrder(connection, statement, result);
        order.verify(connection).setReadOnly(true);
        order.verify(connection).setAutoCommit(false);
        order.verify(connection).createStatement();
        order.verify(statement).setQueryTimeout(5);
        order.verify(statement).executeQuery("SELECT 1");
        order.verify(result).close();
        order.verify(statement).close();
        order.verify(connection).rollback();
        verify(connection, never()).commit();
        verify(statement, never()).executeUpdate(anyString());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void rejectsUnexpectedValueAndRollsBack(int value) throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet result = mock(ResultSet.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT 1")).thenReturn(result);
        when(result.next()).thenReturn(true, false);
        when(result.getInt(1)).thenReturn(value);

        assertThrows(SQLException.class, () -> DatabaseConnectionCheck.verify(connection));
        verify(result).close();
        verify(statement).close();
        verify(connection).rollback();
    }

    @Test
    void rejectsEmptyResult() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet result = mock(ResultSet.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT 1")).thenReturn(result);

        assertThrows(SQLException.class, () -> DatabaseConnectionCheck.verify(connection));
        verify(connection).rollback();
    }

    @Test
    void rejectsNullValue() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet result = mock(ResultSet.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT 1")).thenReturn(result);
        when(result.next()).thenReturn(true, false);
        when(result.getInt(1)).thenReturn(1);
        when(result.wasNull()).thenReturn(true);

        assertThrows(SQLException.class, () -> DatabaseConnectionCheck.verify(connection));
        verify(connection).rollback();
    }

    @Test
    void rejectsExtraRows() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet result = mock(ResultSet.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT 1")).thenReturn(result);
        when(result.next()).thenReturn(true, true);
        when(result.getInt(1)).thenReturn(1);

        assertThrows(SQLException.class, () -> DatabaseConnectionCheck.verify(connection));
        verify(connection).rollback();
    }

    @Test
    void rollsBackAndClosesStatementWhenQueryFails() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT 1")).thenThrow(new SQLException("synthetic failure"));

        assertThrows(SQLException.class, () -> DatabaseConnectionCheck.verify(connection));
        verify(statement).close();
        verify(connection).rollback();
    }

    @Test
    void preservesPrimaryFailureWhenRollbackAlsoFails() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        SQLException original = new SQLException("synthetic query failure", "08006");
        SQLException cleanup = new SQLException("synthetic rollback failure", "28000");
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT 1")).thenThrow(original);
        doThrow(cleanup).when(connection).rollback();

        SQLException thrown = assertThrows(SQLException.class, () -> DatabaseConnectionCheck.verify(connection));

        assertSame(original, thrown);
        assertArrayEquals(new Throwable[]{cleanup}, thrown.getSuppressed());
        var diagnostic = DatabaseConnectionFailure.from(thrown);
        assertSame(original, diagnostic.getCause());
        assertEquals(DatabaseConnectionFailure.Category.UNKNOWN_DATABASE_CONNECTION_FAILURE, diagnostic.category());
    }
}
