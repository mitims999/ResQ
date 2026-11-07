package com.example.resq.execution;

/** Validated input for a simulated report, not an HTTP DTO or persistence entity. */
public record ReportPayload(String reportName, String format, SimulationMode simulateFailure) {

    public enum SimulationMode {
        NONE, TRANSIENT, PERMANENT
    }

    public ReportPayload {
        if (reportName == null || reportName.isBlank()) {
            throw new InvalidPayloadException("reportName", "reportName is required");
        }
        reportName = reportName.strip();
        if (reportName.length() > 100 || reportName.codePoints().anyMatch(Character::isISOControl)) {
            throw new InvalidPayloadException("reportName",
                    "reportName must be at most 100 characters without control characters");
        }
        if (!"CSV".equals(format)) {
            throw new InvalidPayloadException("format", "format must be CSV");
        }
        if (simulateFailure == null) {
            throw new InvalidPayloadException("simulateFailure",
                    "simulateFailure is required: NONE, TRANSIENT, or PERMANENT");
        }
    }

    /** Fixed domain messages/field names; never embeds the rejected value. */
    public static final class InvalidPayloadException extends IllegalArgumentException {
        private final String field;

        private InvalidPayloadException(String field, String message) {
            super(message);
            this.field = field;
        }

        public String field() {
            return field;
        }
    }
}
