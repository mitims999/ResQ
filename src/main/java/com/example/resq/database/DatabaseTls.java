package com.example.resq.database;

import java.util.Properties;

/** TLS driver settings shared by every JDBC connection path. */
final class DatabaseTls {

    static final String SSL_MODE = "verify-full";

    /**
     * Trusts the certificate authorities that ship with Java. Neon's certificates chain to a public
     * root, so no certificate file is needed. pgJDBC still checks the host name under verify-full.
     */
    static final String SSL_FACTORY = "org.postgresql.ssl.DefaultJavaSSLFactory";

    private DatabaseTls() {
    }

    static Properties properties() {
        Properties properties = new Properties();
        properties.setProperty("sslmode", SSL_MODE);
        properties.setProperty("sslfactory", SSL_FACTORY);
        properties.setProperty("connectTimeout", "10");
        properties.setProperty("logServerErrorDetail", "false");
        return properties;
    }
}
