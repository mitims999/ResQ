package com.example.resq.database;

import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Manual JDBC diagnostic. Deliberately does not start Spring, JPA, or Flyway. */
public final class DatabaseConnectionCheck {

    private DatabaseConnectionCheck() {
    }

    public static void main(String[] args) {
        // Keep driver diagnostics from exposing connection details in this process.
        Logger.getLogger("org.postgresql").setLevel(Level.OFF);
        try {
            check(System::getenv);
            System.out.println("DB_CHECK_OK: SELECT 1 returned 1 over verified TLS; no migrations ran.");
        } catch (SQLException | RuntimeException failure) {
            // Preserve the cause internally; print only the fixed, categorized message.
            System.err.println(DatabaseConnectionFailure.from(failure).getMessage());
            System.exit(1);
        }
    }

    // Injectable lookup lets tests verify the entire JDBC path without reading real environment values.
    static void check(Function<String, String> environment) throws SQLException {
        String url = validateUrl(environment.apply("DB_URL"));
        Properties properties = connectionProperties(
                environment.apply("DB_USERNAME"), environment.apply("DB_PASSWORD"));
        try (Connection connection = DriverManager.getConnection(url, properties)) {
            verify(connection);
        }
    }

    static String validateUrl(String url) {
        if (url == null || !url.startsWith("jdbc:postgresql://")) {
            throw new IllegalArgumentException("DB_URL must be a PostgreSQL JDBC URL.");
        }
        URI uri;
        try {
            uri = URI.create(url.substring("jdbc:".length()));
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException("DB_URL has an invalid format.", failure);
        }
        if (uri.getHost() == null || uri.getPort() != 5432
                || uri.getRawUserInfo() != null || uri.getRawFragment() != null
                || (uri.getRawQuery() != null && !"sslmode=verify-full".equals(uri.getRawQuery()))
                || uri.getRawPath() == null || !uri.getRawPath().matches("/[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("Use port 5432 and a database name; only sslmode=verify-full is allowed as a URL option.");
        }
        return url;
    }

    static Properties connectionProperties(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new IllegalArgumentException("DB_USERNAME and DB_PASSWORD are required.");
        }
        Properties properties = new Properties();
        properties.setProperty("user", username);
        properties.setProperty("password", password);
        properties.setProperty("sslmode", "verify-full");
        // LibPQFactory uses pgJDBC's root.crt trust file; verify-full also checks the peer name.
        properties.setProperty("sslfactory", "org.postgresql.ssl.LibPQFactory");
        properties.setProperty("connectTimeout", "10");
        properties.setProperty("loginTimeout", "15");
        properties.setProperty("socketTimeout", "10");
        properties.setProperty("readOnly", "true");
        properties.setProperty("readOnlyMode", "transaction");
        properties.setProperty("logServerErrorDetail", "false");
        properties.setProperty("ApplicationName", "resq-connectivity-check");
        return properties;
    }

    static void verify(Connection connection) throws SQLException {
        connection.setReadOnly(true);
        connection.setAutoCommit(false);
        try {
            try (var statement = connection.createStatement()) {
                statement.setQueryTimeout(5);
                try (var result = statement.executeQuery("SELECT 1")) {
                    if (!result.next() || result.getInt(1) != 1 || result.wasNull() || result.next()) {
                        throw new SQLException("Unexpected connectivity-check result.");
                    }
                }
            }
        } catch (SQLException | RuntimeException failure) {
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        }
        connection.rollback();
    }
}
