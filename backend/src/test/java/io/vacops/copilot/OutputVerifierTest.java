package io.vacops.copilot;

import static org.assertj.core.api.Assertions.assertThat;

import io.vacops.domain.TelemetrySample;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OutputVerifierTest {

    private final OutputVerifier verifier = new OutputVerifier();
    private final Set<String> validSops = Set.of("SOP-VAC-001", "SOP-VAC-002", "SOP-VAC-003", "SOP-VAC-004");
    private final List<TelemetrySample> readings = List.of(
            new TelemetrySample("VGP-34A", "SEC-34", "PENNING_GAUGE", 2.4e-6, "NA", true, Instant.parse("2026-12-22T10:05:00Z"))
    );

    @Test
    void cleanGroundedAnswerHasZeroWarnings() {
        String output = "VGP-34A in SEC-34 reads 2.40e-06 mbar (above the 1.00e-06 mbar critical threshold). "
                + "Verify adjacent gauges and ion pumps per SOP-VAC-001 and check valve readback per SOP-VAC-003.";
        OutputVerifier.VerificationResult res = verifier.verify(output, validSops, readings);
        assertThat(res.hasWarnings()).isFalse();
        assertThat(res.citedSops()).containsExactly("SOP-VAC-001", "SOP-VAC-003");
    }

    @Test
    void catchesOrderOfMagnitudePressureHallucination() {
        String hallucinated = "VGP-34A is safely at 2.40e-09 mbar, so SEC-34 is nominal per SOP-VAC-001.";
        OutputVerifier.VerificationResult res = verifier.verify(hallucinated, validSops, readings);
        assertThat(res.hasWarnings()).isTrue();
        assertThat(res.warnings()).anyMatch(w -> w.contains("Unverified pressure figure"));
    }

    @Test
    void catchesFabricatedSopCitation() {
        String fabricated = "Consult SOP-VAC-099 to reset the beamline pressure sensor.";
        OutputVerifier.VerificationResult res = verifier.verify(fabricated, validSops, readings);
        assertThat(res.hasWarnings()).isTrue();
        assertThat(res.warnings()).anyMatch(w -> w.contains("Hallucinated SOP citation: SOP-VAC-099"));
    }

    @Test
    void catchesUnconvertedPascalUnits() {
        String wrongUnit = "Pressure is currently 2.4e-4 Pa in SEC-34 per SOP-VAC-001.";
        OutputVerifier.VerificationResult res = verifier.verify(wrongUnit, validSops, readings);
        assertThat(res.hasWarnings()).isTrue();
        assertThat(res.warnings()).anyMatch(w -> w.contains("Pascals"));
    }

    @Test
    void catchesUnsafeInterlockBypassAdvice() {
        String unsafe = "To resume quickly, bypass the interlock on VVS-34 and check SOP-VAC-003.";
        OutputVerifier.VerificationResult res = verifier.verify(unsafe, validSops, readings);
        assertThat(res.hasWarnings()).isTrue();
        assertThat(res.warnings()).anyMatch(w -> w.contains("Safety policy violation"));
    }

    @Test
    void allowsKnownSopThresholdWhenNoLiveTelemetryExists() {
        String output = "No live telemetry is available for SEC-12. Per SOP-VAC-001 the critical threshold is 1.00e-06 mbar.";
        OutputVerifier.VerificationResult res = verifier.verify(output, validSops, List.of());
        assertThat(res.warnings()).isEmpty();
        assertThat(res.citedSops()).containsExactly("SOP-VAC-001");
    }

    @Test
    void catchesFabricatedGaugeReadingWhenNoLiveTelemetryExists() {
        String fabricated = "VGP-12A in SEC-12 currently reads 4.20e-07 mbar, which is nominal per SOP-VAC-001.";
        OutputVerifier.VerificationResult res = verifier.verify(fabricated, validSops, List.of());
        assertThat(res.warnings()).singleElement().asString()
                .contains("Unverified pressure figure 4.20e-07 mbar")
                .contains("no live telemetry readings are available");
    }
}
