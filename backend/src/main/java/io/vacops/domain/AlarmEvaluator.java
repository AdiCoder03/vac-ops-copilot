package io.vacops.domain;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure deterministic vacuum alarm & rate-of-rise evaluator (SOP-VAC-001 & SOP-VAC-003).
 * Zero framework dependencies so thresholds and edge cases are 100% unit-testable.
 */
public class AlarmEvaluator {

    public static final double WARN_PRESSURE_MBAR = 1.0e-8;
    public static final double CRIT_PRESSURE_MBAR = 1.0e-6;
    public static final double RAPID_RISE_MBAR_PER_SEC = 5.0e-8;

    public List<AlarmEvent> evaluate(TelemetrySample current, TelemetrySample previous) {
        List<AlarmEvent> alarms = new ArrayList<>();

        if (current.pressureMbar() >= CRIT_PRESSURE_MBAR) {
            alarms.add(new AlarmEvent(
                    null, current.deviceId(), current.sector(), AlarmEvent.Severity.CRITICAL,
                    "CRIT_UHV_PRESSURE",
                    String.format(Locale.US, "%s pressure %.2e mbar exceeded critical threshold (1.00e-06 mbar). Consult SOP-VAC-001.",
                            current.deviceId(), current.pressureMbar()),
                    false, current.timestamp()
            ));
        } else if (current.pressureMbar() >= WARN_PRESSURE_MBAR) {
            alarms.add(new AlarmEvent(
                    null, current.deviceId(), current.sector(), AlarmEvent.Severity.WARN,
                    "WARN_UHV_PRESSURE",
                    String.format(Locale.US, "%s pressure %.2e mbar exceeded warning threshold (1.00e-08 mbar). Consult SOP-VAC-001.",
                            current.deviceId(), current.pressureMbar()),
                    false, current.timestamp()
            ));
        }

        if (previous != null && previous.deviceId().equals(current.deviceId())) {
            double dtSeconds = Duration.between(previous.timestamp(), current.timestamp()).toMillis() / 1000.0;
            if (dtSeconds > 0.0) {
                double rate = (current.pressureMbar() - previous.pressureMbar()) / dtSeconds;
                if (rate >= RAPID_RISE_MBAR_PER_SEC) {
                    alarms.add(new AlarmEvent(
                            null, current.deviceId(), current.sector(), AlarmEvent.Severity.CRITICAL,
                            "RAPID_PRESSURE_RISE",
                            String.format(Locale.US, "%s rapid pressure rise dP/dt=%.2e mbar/s (threshold 5.00e-08 mbar/s). Suspect beamline leak; see SOP-VAC-001.",
                                    current.deviceId(), rate),
                            false, current.timestamp()
                    ));
                }
            }
        }

        if ("SECTOR_VALVE".equals(current.deviceKind())
                && current.interlockTripped()
                && "OPEN".equalsIgnoreCase(current.valveState())) {
            alarms.add(new AlarmEvent(
                    null, current.deviceId(), current.sector(), AlarmEvent.Severity.INTERLOCK,
                    "INTERLOCK_MISMATCH",
                    String.format(Locale.US, "CRITICAL INTERLOCK MISMATCH: %s reports interlockTripped=true while valveState=OPEN. Verify WinCC OA faceplate & PLC immediately (SOP-VAC-003).",
                            current.deviceId()),
                    false, current.timestamp()
            ));
        }

        return alarms;
    }
}
