package com.example.resq.database;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.channels.UnresolvedAddressException;
import java.nio.charset.StandardCharsets;
import java.security.cert.CertPathBuilderException;
import java.security.cert.CertPathValidatorException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.sql.SQLException;
import java.sql.SQLInvalidAuthorizationSpecException;
import java.time.Duration;
import java.util.stream.Stream;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static com.example.resq.database.DatabaseConnectionFailure.Category.*;
import static org.junit.jupiter.api.Assertions.*;

class DatabaseConnectionFailureTests {

    private static final String PRIVATE_TEXT = "synthetic-private-detail";

    static Stream<Arguments> classifications() {
        return Stream.of(
                Arguments.of(AUTHENTICATION_FAILURE, new SQLException(PRIVATE_TEXT, "28P01")),
                Arguments.of(AUTHENTICATION_FAILURE, new SQLException(PRIVATE_TEXT, "28000")),
                Arguments.of(AUTHENTICATION_FAILURE, new SQLInvalidAuthorizationSpecException(PRIVATE_TEXT)),
                Arguments.of(AUTHENTICATION_FAILURE,
                        new SQLException(PRIVATE_TEXT, "08006", new SQLException(PRIVATE_TEXT, "28P01"))),
                Arguments.of(TLS_VERIFICATION_FAILURE, new SSLHandshakeException(PRIVATE_TEXT)),
                Arguments.of(TLS_VERIFICATION_FAILURE, new SSLPeerUnverifiedException(PRIVATE_TEXT)),
                Arguments.of(TLS_VERIFICATION_FAILURE, new CertificateException(PRIVATE_TEXT)),
                Arguments.of(TLS_CERTIFICATE_TRUST_FAILURE, new CertPathValidatorException(PRIVATE_TEXT)),
                Arguments.of(TLS_CERTIFICATE_TRUST_FAILURE, new CertPathBuilderException(PRIVATE_TEXT)),
                Arguments.of(TLS_CERTIFICATE_TRUST_FAILURE, new CertificateExpiredException(PRIVATE_TEXT)),
                Arguments.of(TLS_CERTIFICATE_TRUST_FAILURE, new CertificateNotYetValidException(PRIVATE_TEXT)),
                Arguments.of(TLS_VERIFICATION_FAILURE, new SSLException(PRIVATE_TEXT)),
                Arguments.of(TLS_VERIFICATION_FAILURE,
                        new SQLException(PRIVATE_TEXT, "08006", new SSLHandshakeException(PRIVATE_TEXT))),
                Arguments.of(TLS_HOSTNAME_MISMATCH, new SQLException(
                        "The hostname " + PRIVATE_TEXT + " could not be verified by hostnameverifier PgjdbcHostnameVerifier.",
                        "08006")),
                Arguments.of(TLS_CERTIFICATE_TRUST_FAILURE, new SQLException(
                        "Could not open SSL root certificate file " + PRIVATE_TEXT + ".", "08006")),
                Arguments.of(TLS_CERTIFICATE_TRUST_FAILURE, new SQLException(
                        "Loading the SSL root certificate " + PRIVATE_TEXT + " into a TrustManager failed.", "08006")),
                Arguments.of(NETWORK_OR_DNS_FAILURE, new UnknownHostException(PRIVATE_TEXT)),
                Arguments.of(NETWORK_OR_DNS_FAILURE, new ConnectException(PRIVATE_TEXT)),
                Arguments.of(NETWORK_OR_DNS_FAILURE, new NoRouteToHostException(PRIVATE_TEXT)),
                Arguments.of(NETWORK_OR_DNS_FAILURE, new SocketTimeoutException(PRIVATE_TEXT)),
                Arguments.of(NETWORK_OR_DNS_FAILURE, new SocketException(PRIVATE_TEXT)),
                Arguments.of(NETWORK_OR_DNS_FAILURE, new UnresolvedAddressException()),
                Arguments.of(NETWORK_OR_DNS_FAILURE,
                        new SQLException(PRIVATE_TEXT, "08001", new UnknownHostException(PRIVATE_TEXT))),
                Arguments.of(INVALID_JDBC_CONFIGURATION, new IllegalArgumentException(PRIVATE_TEXT)),
                Arguments.of(INVALID_JDBC_CONFIGURATION, new SQLException(PRIVATE_TEXT, "3D000")),
                Arguments.of(INVALID_JDBC_CONFIGURATION, new SQLException(PRIVATE_TEXT, "22023")),
                Arguments.of(INVALID_JDBC_CONFIGURATION,
                        new SQLException("No suitable driver found for " + PRIVATE_TEXT, "08001")),
                Arguments.of(UNKNOWN_DATABASE_CONNECTION_FAILURE, new SQLException(PRIVATE_TEXT, "08001")),
                Arguments.of(UNKNOWN_DATABASE_CONNECTION_FAILURE, new SQLException(PRIVATE_TEXT, "08006")),
                Arguments.of(UNKNOWN_DATABASE_CONNECTION_FAILURE, new SQLException(PRIVATE_TEXT, "08004")),
                Arguments.of(UNKNOWN_DATABASE_CONNECTION_FAILURE, new SQLException(PRIVATE_TEXT, "08P01")),
                Arguments.of(UNKNOWN_DATABASE_CONNECTION_FAILURE, new SQLException(PRIVATE_TEXT, "42501")),
                Arguments.of(UNKNOWN_DATABASE_CONNECTION_FAILURE, new SQLException(PRIVATE_TEXT, "57P03")),
                Arguments.of(UNKNOWN_DATABASE_CONNECTION_FAILURE, new SQLException(PRIVATE_TEXT)),
                Arguments.of(UNKNOWN_DATABASE_CONNECTION_FAILURE, new RuntimeException(PRIVATE_TEXT)),
                Arguments.of(UNKNOWN_DATABASE_CONNECTION_FAILURE, new SQLException(PRIVATE_TEXT, "28" + PRIVATE_TEXT))
        );
    }

    @ParameterizedTest(name = "{index}: {0}")
    @MethodSource("classifications")
    void classifiesWithoutExposingDetailsAndRetainsOriginalCause(
            DatabaseConnectionFailure.Category expected, Throwable original) {
        var diagnostic = DatabaseConnectionFailure.from(original);
        assertEquals(expected, diagnostic.category());
        assertSame(original, diagnostic.getCause());
        assertTrue(diagnostic.getMessage().startsWith("DB_CHECK_FAILED [" + expected + "]: "));
        assertFalse(diagnostic.getMessage().contains(PRIVATE_TEXT));
        assertFalse(diagnostic.toString().contains(PRIVATE_TEXT));

        var bytes = new ByteArrayOutputStream();
        try (var output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            // This is the same safe-message-only operation used by the CLI catch block.
            output.println(diagnostic.getMessage());
        }
        assertEquals(diagnostic.getMessage() + System.lineSeparator(), bytes.toString(StandardCharsets.UTF_8));
        assertFalse(bytes.toString(StandardCharsets.UTF_8).contains(PRIVATE_TEXT));
    }

    @Test
    void followsJdbcNextExceptionChain() {
        SQLException original = new SQLException(PRIVATE_TEXT, "08006");
        original.setNextException(new SQLException(PRIVATE_TEXT, "28P01"));
        assertEquals(AUTHENTICATION_FAILURE, DatabaseConnectionFailure.from(original).category());
    }

    @Test
    void certificateEvidenceOutranksGenericNetworkWrapper() {
        SocketException original = new SocketException(PRIVATE_TEXT);
        original.initCause(new CertPathValidatorException(PRIVATE_TEXT));
        assertEquals(TLS_CERTIFICATE_TRUST_FAILURE, DatabaseConnectionFailure.from(original).category());
    }

    @Test
    void networkTimeoutInsideTlsHandshakeRemainsNetworkFailure() {
        SSLHandshakeException original = new SSLHandshakeException(PRIVATE_TEXT);
        original.initCause(new SocketTimeoutException(PRIVATE_TEXT));
        assertEquals(NETWORK_OR_DNS_FAILURE, DatabaseConnectionFailure.from(original).category());
    }

    @Test
    void doesNotGuessCategoryFromArbitraryErrorText() {
        var original = new SQLException("password authentication failed; SSL; DNS " + PRIVATE_TEXT, "08006");
        assertEquals(UNKNOWN_DATABASE_CONNECTION_FAILURE, DatabaseConnectionFailure.from(original).category());
    }

    @Test
    void ignoresSecondaryCleanupCategoryButKeepsItsEvidenceInternally() {
        var original = new SQLException(PRIVATE_TEXT);
        var cleanup = new SQLInvalidAuthorizationSpecException(PRIVATE_TEXT);
        original.addSuppressed(cleanup);
        var diagnostic = DatabaseConnectionFailure.from(original);
        assertEquals(UNKNOWN_DATABASE_CONNECTION_FAILURE, diagnostic.category());
        assertSame(cleanup, diagnostic.getCause().getSuppressed()[0]);
    }

    @Test
    void handlesCyclicCauseAndJdbcChainsWithoutHanging() {
        var original = new SQLException(PRIVATE_TEXT);
        var next = new SQLException(PRIVATE_TEXT);
        original.setNextException(next);
        next.setNextException(original);
        original.initCause(next);
        next.initCause(original);
        assertTimeoutPreemptively(Duration.ofSeconds(2), () ->
                assertEquals(UNKNOWN_DATABASE_CONNECTION_FAILURE,
                        DatabaseConnectionFailure.from(original).category()));
    }

    @Test
    void malformedUrlCauseRemainsAvailableWithoutBeingPrinted() {
        var failure = assertThrows(IllegalArgumentException.class,
                () -> DatabaseConnectionCheck.validateUrl("jdbc:postgresql://bad host:5432/postgres"));
        assertInstanceOf(IllegalArgumentException.class, failure.getCause());
        var diagnostic = DatabaseConnectionFailure.from(failure);
        assertSame(failure, diagnostic.getCause());
        assertEquals(INVALID_JDBC_CONFIGURATION, diagnostic.category());
        assertFalse(diagnostic.getMessage().contains("bad host"));
    }

    @Test
    void followsWrappedHandshakeToTrustFailureRatherThanAssumingHostnameMismatch() {
        var handshake = new SSLHandshakeException(PRIVATE_TEXT);
        handshake.initCause(new CertPathValidatorException(PRIVATE_TEXT));
        var original = new SQLException(PRIVATE_TEXT, "08006", handshake);
        var diagnostic = DatabaseConnectionFailure.from(original);
        assertEquals(TLS_CERTIFICATE_TRUST_FAILURE, diagnostic.category());
        assertSame(original, diagnostic.getCause());
        assertFalse(diagnostic.getMessage().contains(PRIVATE_TEXT));
    }

    @Test
    void conflictingTrustAndHostnameEvidenceRemainsGenericTls() {
        var original = new SQLException("The hostname " + PRIVATE_TEXT
                + " could not be verified by hostnameverifier PgjdbcHostnameVerifier.", "08006",
                new CertPathValidatorException(PRIVATE_TEXT));
        assertEquals(TLS_VERIFICATION_FAILURE, DatabaseConnectionFailure.from(original).category());
    }
}
