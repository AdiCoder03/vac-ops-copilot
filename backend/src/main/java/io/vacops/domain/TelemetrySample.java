package io.vacops.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable telemetry reading from a vacuum sector device (Penning gauge, ion pump, or sector valve).
 * Pressure is strictly expressed in mbar.
 */
public record TelemetrySample(
        String deviceId,
        String sector,
        String deviceKind,
        double pressureMbar,
        String valveState,
        boolean interlockTripped,
        Instant timestamp
) {
    public TelemetrySample {
        Objects.requireNonNull(deviceId, "deviceId");
        Objects.requireNonNull(sector, "sector");
        Objects.requireNonNull(deviceKind, "deviceKind");
        Objects.requireNonNull(valveState, "valveState");
        Objects.requireNonNull(timestamp, "timestamp");
        if (!Double.isFinite(pressureMbar) || pressureMbar <= 0.0) {
            throw new IllegalArgumentException("pressureMbar must be finite and positive, got: " + pressureMbar);
        }
    }
}
