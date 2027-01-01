package com.example.resq.job;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/** Versioned hash of validated semantic values, independent of incoming JSON field order. */
public final class RequestFingerprint {
    private RequestFingerprint() { }

    public static String of(JobRequest request) {
        Objects.requireNonNull(request);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            add(digest, "resq-request-v1");
            add(digest, request.jobType().name());
            add(digest, request.payload().reportName());
            add(digest, request.payload().format());
            add(digest, request.payload().simulateFailure().name());
            return "v1:" + HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("Required SHA-256 implementation is unavailable", impossible);
        }
    }

    private static void add(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
        digest.update(bytes);
    }
}
