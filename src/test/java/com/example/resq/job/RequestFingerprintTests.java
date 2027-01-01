package com.example.resq.job;

import com.example.resq.execution.ReportPayload;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RequestFingerprintTests {
    @Test
    void fingerprintsNormalizedValuesWithoutRawPayloadAndFitsStorage() {
        String hash = RequestFingerprint.of(JobFixtures.request("  sales  "));
        assertEquals(hash, RequestFingerprint.of(JobFixtures.request("sales")));
        assertTrue(hash.matches("v1:[0-9a-f]{64}"));
        assertTrue(hash.length() <= 80);
        assertNotEquals(hash, RequestFingerprint.of(JobFixtures.request("other")));
        assertNotEquals(hash, RequestFingerprint.of(new JobRequest(JobType.GENERATE_REPORT,
                new ReportPayload("sales", "CSV", ReportPayload.SimulationMode.TRANSIENT))));
    }
}
