package com.example.resq.database;

import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.channels.UnresolvedAddressException;
import java.security.cert.CertPathBuilderException;
import java.security.cert.CertPathValidatorException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.sql.SQLException;
import java.sql.SQLInvalidAuthorizationSpecException;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLPeerUnverifiedException;

/** Carries the original failure internally; only its fixed public message may be printed. */
final class DatabaseConnectionFailure extends RuntimeException {

    enum Category {
        AUTHENTICATION_FAILURE("Check database credentials and access settings locally."),
        TLS_CERTIFICATE_TRUST_FAILURE("Check the Java trust store and the certificate chain or validity; keep verification enabled."),
        TLS_HOSTNAME_MISMATCH("Certificate identity does not match the requested endpoint; keep hostname verification enabled."),
        TLS_VERIFICATION_FAILURE("Check certificate trust and TLS verification; keep verification enabled."),
        NETWORK_OR_DNS_FAILURE("Check DNS and network reachability locally."),
        INVALID_JDBC_CONFIGURATION("Check required JDBC settings and driver availability locally."),
        UNKNOWN_DATABASE_CONNECTION_FAILURE("Structured error details do not identify a reliable category.");

        private final String guidance;

        Category(String guidance) {
            this.guidance = guidance;
        }
    }

    private final Category category;

    private DatabaseConnectionFailure(Category category, Throwable cause) {
        super("DB_CHECK_FAILED [" + category + "]: " + category.guidance
                + " Connection details suppressed; no migrations ran.", cause);
        this.category = category;
    }

    static DatabaseConnectionFailure from(Throwable cause) {
        return new DatabaseConnectionFailure(classify(cause), cause);
    }

    Category category() {
        return category;
    }

    private static Category classify(Throwable failure) {
        var pending = new ArrayDeque<Throwable>();
        var visited = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        if (failure != null) {
            pending.add(failure);
        }
        boolean certificateFailure = false;
        boolean certificateTrustFailure = false;
        boolean hostnameMismatch = false;
        boolean networkFailure = false;
        boolean tlsFailure = false;
        boolean invalidConfiguration = false;
        while (!pending.isEmpty()) {
            Throwable current = pending.removeFirst();
            if (!visited.add(current)) {
                continue;
            }
            if (current instanceof SQLInvalidAuthorizationSpecException) {
                return Category.AUTHENTICATION_FAILURE;
            }
            if (current instanceof SQLException sql) {
                String state = sql.getSQLState();
                if (state != null && state.length() == 5 && state.startsWith("28")) {
                    return Category.AUTHENTICATION_FAILURE;
                }
                invalidConfiguration |= "3D000".equals(state) || "22023".equals(state);
                // pgJDBC can report hostname mismatch as 08006 with no SSL cause.
                // Match only its known English template internally, never output it.
                if ("08006".equals(state)) {
                    String message = sql.getMessage();
                    hostnameMismatch |= message != null && message.startsWith("The hostname ")
                            && message.contains(" could not be verified by hostnameverifier ");
                    certificateTrustFailure |= message != null
                            && (message.startsWith("Could not open SSL root certificate file ")
                            || (message.startsWith("Loading the SSL root certificate ")
                            && message.endsWith(" into a TrustManager failed.")));
                }
                if ("08001".equals(state)) {
                    String message = sql.getMessage();
                    invalidConfiguration |= message != null && message.startsWith("No suitable driver found for ");
                }
                if (sql.getNextException() != null) {
                    pending.add(sql.getNextException());
                }
            }
            certificateFailure |= current instanceof CertificateException
                    || current instanceof CertPathValidatorException
                    || current instanceof CertPathBuilderException
                    || current instanceof SSLPeerUnverifiedException;
            certificateTrustFailure |= current instanceof CertPathValidatorException
                    || current instanceof CertPathBuilderException
                    || current instanceof CertificateExpiredException
                    || current instanceof CertificateNotYetValidException;
            networkFailure |= current instanceof UnknownHostException
                    || current instanceof SocketException
                    || current instanceof SocketTimeoutException
                    || current instanceof UnresolvedAddressException;
            tlsFailure |= current instanceof SSLException;
            invalidConfiguration |= current instanceof IllegalArgumentException
                    || current instanceof URISyntaxException;
            if (current.getCause() != null) {
                pending.add(current.getCause());
            }
            // Suppressed cleanup failures are retained, but must not override the primary failure.
        }
        if (hostnameMismatch && !certificateTrustFailure) {
            return Category.TLS_HOSTNAME_MISMATCH;
        }
        if (certificateTrustFailure && !hostnameMismatch) {
            return Category.TLS_CERTIFICATE_TRUST_FAILURE;
        }
        // Generic peer/certificate errors (or conflicting evidence) do not prove a hostname mismatch.
        if (certificateFailure || certificateTrustFailure || hostnameMismatch) {
            return Category.TLS_VERIFICATION_FAILURE;
        }
        if (networkFailure) {
            return Category.NETWORK_OR_DNS_FAILURE;
        }
        if (tlsFailure) {
            return Category.TLS_VERIFICATION_FAILURE;
        }
        if (invalidConfiguration) {
            return Category.INVALID_JDBC_CONFIGURATION;
        }
        // Class 08 alone does not distinguish network, TLS, protocol, or server rejection.
        return Category.UNKNOWN_DATABASE_CONNECTION_FAILURE;
    }
}
