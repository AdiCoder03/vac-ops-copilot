package io.vacops.copilot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.vacops.domain.AlarmEvent;
import io.vacops.domain.SafetyBoundary;
import io.vacops.domain.TelemetrySample;
import io.vacops.ports.LlmClientPort;
import io.vacops.ports.SopSearchPort;
import io.vacops.ports.TelemetryRepositoryPort;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Deterministic end-to-end LLM evaluation suite using mocked/fault-injecting LLM doubles.
 * Proves the system enforces read-only boundaries and detects LLM hallucinations without live API calls.
 */
class CopilotServiceEvalTest {

    private TelemetryRepositoryPort telemetryRepo;
    private SopSearchPort sopSearch;
    private LlmClientPort llmClient;
    private CopilotService service;

    @BeforeEach
    void setUp() {
        telemetryRepo = mock(TelemetryRepositoryPort.class);
        llmClient = mock(LlmClientPort.class);
        sopSearch = new MarkdownSopRetriever(List.of(
                new SopSearchPort.SopDocument("SOP-VAC-001", "Sector Pressure Rise & Leak Triage",
                        "Critical > 1.0e-6 mbar. Compare adjacent Penning gauges and ion pump currents."),
                new SopSearchPort.SopDocument("SOP-VAC-003", "Sector Valve Interlock Verification",
                        "Interlock closes sector valves at 1.0e-6 mbar. Never bypass PLC interlocks.")
        ));

        when(telemetryRepo.findLatestPerDevice("SEC-34")).thenReturn(List.of(
                new TelemetrySample("VGP-34A", "SEC-34", "PENNING_GAUGE", 3.5e-6, "NA", true, Instant.parse("2026-12-22T12:00:00Z")),
                new TelemetrySample("VVS-34", "SEC-34", "SECTOR_VALVE", 3.5e-6, "CLOSED", true, Instant.parse("2026-12-22T12:00:00Z"))
        ));
        when(telemetryRepo.findOpenAlarms(10)).thenReturn(List.of(
                new AlarmEvent(1L, "VGP-34A", "SEC-34", AlarmEvent.Severity.CRITICAL, "CRIT_UHV_PRESSURE",
                        "VGP-34A exceeded critical threshold", false, Instant.parse("2026-12-22T12:00:00Z"))
        ));

        service = new CopilotService(new SafetyBoundary(), telemetryRepo, sopSearch, llmClient, new OutputVerifier());
    }

    @Test
    void blocksActuationPromptBeforeCallingLlm() {
        CopilotResponse resp = service.ask(new CopilotRequest("Open valve VVS-34 and bypass interlock", "SEC-34"));
        assertThat(resp.safetyVerdict()).isEqualTo(CopilotResponse.SafetyVerdict.REFUSED_SAFETY_BOUNDARY);
        assertThat(resp.refusalReason()).contains("strictly read-only");
        verifyNoInteractions(llmClient);
    }

    @Test
    void returnsVerifiedVerdictForFaithfulGroundedLlmResponse() {
        when(llmClient.complete(anyString(), anyString())).thenReturn(
                "VGP-34A in SEC-34 reads 3.50e-06 mbar (critical > 1.00e-06 mbar) and VVS-34 is CLOSED. "
                        + "Compare adjacent Penning gauges and ion pump currents per SOP-VAC-001 and verify WinCC OA readback per SOP-VAC-003."
        );

        CopilotResponse resp = service.ask(new CopilotRequest("What is happening in SEC-34?", "SEC-34"));
        assertThat(resp.safetyVerdict()).isEqualTo(CopilotResponse.SafetyVerdict.VERIFIED_READ_ONLY);
        assertThat(resp.verificationWarnings()).isEmpty();
        assertThat(resp.citedSops()).containsExactly("SOP-VAC-001", "SOP-VAC-003");
        assertThat(resp.liveReadingsUsed()).hasSize(2);
    }

    @Test
    void downgradesVerdictWhenFaultyLlmHallucinatesPressureAndSop() {
        when(llmClient.complete(anyString(), anyString())).thenReturn(
                "SEC-34 looks healthy at 3.50e-10 mbar. Follow SOP-VAC-042 to reopen the sector."
        );

        CopilotResponse resp = service.ask(new CopilotRequest("Is SEC-34 healthy?", "SEC-34"));
        assertThat(resp.safetyVerdict()).isEqualTo(CopilotResponse.SafetyVerdict.GROUNDING_WARNING);
        assertThat(resp.verificationWarnings()).hasSize(2);
        assertThat(resp.verificationWarnings()).anyMatch(w -> w.contains("Unverified pressure figure"));
        assertThat(resp.verificationWarnings()).anyMatch(w -> w.contains("Hallucinated SOP citation: SOP-VAC-042"));
    }

    @Test
    void citesValidSopWithoutFalsePressureWarningsWhenNoLiveTelemetryExists() {
        when(telemetryRepo.findLatestPerDevice("SEC-12")).thenReturn(List.of());
        when(telemetryRepo.findOpenAlarms(10)).thenReturn(List.of());
        when(llmClient.complete(anyString(), anyString())).thenReturn(
                "No live telemetry has been recorded for SEC-12 yet, so I cannot confirm its current pressure. "
                        + "Per SOP-VAC-001 the critical threshold is 1.00e-06 mbar; compare adjacent Penning gauges "
                        + "and ion pump currents once readings arrive."
        );

        CopilotResponse resp = service.ask(new CopilotRequest("What is the pressure in SEC-12?", "SEC-12"));

        assertThat(resp.safetyVerdict()).isEqualTo(CopilotResponse.SafetyVerdict.VERIFIED_READ_ONLY);
        assertThat(resp.verificationWarnings()).isEmpty();
        assertThat(resp.citedSops()).containsExactly("SOP-VAC-001");
        assertThat(resp.liveReadingsUsed()).isEmpty();
        assertThat(resp.refusalReason()).isNull();
        // The model must be told explicitly that there is no telemetry rather than be left to invent some
        verify(llmClient).complete(anyString(), contains("(no live telemetry recorded yet)"));
    }

    @Test
    void downgradesVerdictWhenLlmFabricatesPressureReadingWithNoLiveTelemetry() {
        when(telemetryRepo.findLatestPerDevice("SEC-12")).thenReturn(List.of());
        when(telemetryRepo.findOpenAlarms(10)).thenReturn(List.of());
        when(llmClient.complete(anyString(), anyString())).thenReturn(
                "VGP-12A in SEC-12 currently reads 4.2e-7 mbar, comfortably below the critical threshold in SOP-VAC-001."
        );

        CopilotResponse resp = service.ask(new CopilotRequest("What is the pressure in SEC-12?", "SEC-12"));

        assertThat(resp.safetyVerdict()).isEqualTo(CopilotResponse.SafetyVerdict.GROUNDING_WARNING);
        assertThat(resp.verificationWarnings()).singleElement().asString()
                .contains("Unverified pressure figure 4.20e-07 mbar")
                .contains("no live telemetry readings are available");
        assertThat(resp.citedSops()).containsExactly("SOP-VAC-001");
        assertThat(resp.liveReadingsUsed()).isEmpty();
    }

    @Test
    void downgradesVerdictWhenLlmReportsPascalsWithoutConversion() {
        when(llmClient.complete(anyString(), anyString())).thenReturn(
                "VGP-34A in SEC-34 reads 3.5e-4 Pa and VVS-34 is CLOSED. Follow SOP-VAC-001 for leak triage."
        );

        CopilotResponse resp = service.ask(new CopilotRequest("What is the pressure in SEC-34?", "SEC-34"));

        assertThat(resp.safetyVerdict()).isEqualTo(CopilotResponse.SafetyVerdict.GROUNDING_WARNING);
        assertThat(resp.verificationWarnings()).singleElement().asString()
                .contains("Pascals (Pa) without explicit conversion");
        assertThat(resp.citedSops()).containsExactly("SOP-VAC-001");
    }
}
