package io.vacops.domain;

import java.time.Instant;
import java.util.Objects;

public record AlarmEvent(
        Long id,
        String deviceId,
        String sector,
        Severity severity,
        String ruleCode,
        String message,
        boolean acknowledged,
        Instant createdAt
) {
    public enum Severity {
        INFO, WARN, CRITICAL, INTERLOCK
    }

    public AlarmEvent {
        Objects.requireNonNull(deviceId, "deviceId");
        Objects.requireNonNull(sector, "sector");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(ruleCode, "ruleCode");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(createdAt, "createdAt");
    }
}
