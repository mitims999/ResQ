package com.example.resq.execution;

import org.junit.jupiter.api.Test;

import static com.example.resq.execution.ReportPayload.SimulationMode.NONE;
import static org.junit.jupiter.api.Assertions.*;

class ReportPayloadTests {

    @Test
    void acceptsAndNormalizesValidInput() {
        ReportPayload payload = new ReportPayload("  monthly-sales  ", "CSV", NONE);
        assertEquals("monthly-sales", payload.reportName());
        assertEquals("CSV", payload.format());
        assertEquals(NONE, payload.simulateFailure());
    }

    @Test
    void enforcesNameLengthAndRequiredFields() {
        assertEquals(100, new ReportPayload("a".repeat(100), "CSV", NONE).reportName().length());
        for (String name : new String[]{null, "", " \t ", "a".repeat(101), "sales\nreport", "sales\u0000report"}) {
            assertThrows(IllegalArgumentException.class, () -> new ReportPayload(name, "CSV", NONE));
        }
        assertThrows(IllegalArgumentException.class, () -> new ReportPayload("sales", "CSV", null));
    }

    @Test
    void rejectsMissingOrUnsupportedFormats() {
        for (String format : new String[]{null, "", "PDF", "csv", " CSV "}) {
            assertThrows(IllegalArgumentException.class, () -> new ReportPayload("sales", format, NONE));
        }
    }
}
