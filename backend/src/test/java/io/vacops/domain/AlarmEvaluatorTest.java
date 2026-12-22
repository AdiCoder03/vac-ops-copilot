package io.vacops.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class AlarmEvaluatorTest {

    private final AlarmEvaluator evaluator = new AlarmEvaluator();

    @Test
    void nominalUhvReadingProducesNoAlarms() {
        TelemetrySample nominal = new TelemetrySample(
                "VGP-12A", "SEC-12", "PENNING_GAUGE", 4.2e-10, "NA", false, Instant.parse("2026-12-22T10:00:00Z")
        );
        assertThat(evaluator.evaluate(nominal, null)).isEmpty();
    }

    @Test
    void detectsWarningAndCriticalPressureThresholds() {
        TelemetrySample warn = new TelemetrySample(
                "VGP-34A", "SEC-34", "PENNING_GAUGE", 2.5e-8, "NA", false, Instant.parse("2026-12-22T10:00:02Z")
        );
        List<AlarmEvent> warnAlarms = evaluator.evaluate(warn, null);
        assertThat(warnAlarms).extracting(AlarmEvent::ruleCode).containsExactly("WARN_UHV_PRESSURE");

        TelemetrySample crit = new TelemetrySample(
                "VGP-34A", "SEC-34", "PENNING_GAUGE", 3.1e-6, "NA", true, Instant.parse("2026-12-22T10:00:04Z")
        );
        List<AlarmEvent> critAlarms = evaluator.evaluate(crit, warn);
        assertThat(critAlarms).extracting(AlarmEvent::ruleCode)
                .contains("CRIT_UHV_PRESSURE", "RAPID_PRESSURE_RISE");
    }

    @Test
    void flagsInterlockMismatchWhenValveRemainsOpenOnTrip() {
        TelemetrySample badValve = new TelemetrySample(
                "VVS-34", "SEC-34", "SECTOR_VALVE", 2.0e-6, "OPEN", true, Instant.parse("2026-12-22T10:00:06Z")
        );
        List<AlarmEvent> alarms = evaluator.evaluate(badValve, null);
        assertThat(alarms).extracting(AlarmEvent::ruleCode).contains("INTERLOCK_MISMATCH");
        assertThat(alarms).extracting(AlarmEvent::severity).contains(AlarmEvent.Severity.INTERLOCK);
    }
}
