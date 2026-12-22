package io.vacops.copilot;

import io.vacops.domain.AlarmEvent;
import io.vacops.domain.SafetyBoundary;
import io.vacops.domain.TelemetrySample;
import io.vacops.ports.LlmClientPort;
import io.vacops.ports.SopSearchPort;
import io.vacops.ports.TelemetryRepositoryPort;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Orchestrates read-only operator assistance:
 *   SafetyBoundary (pre-check) -> Live DB snapshot + SOP RAG -> LlmClientPort -> OutputVerifier (post-check).
 */
public class CopilotService {

    private static final String SYSTEM_PROMPT = """
            You are a strictly READ-ONLY Vacuum Operations Copilot for accelerator vacuum systems.
            Rules:
            1. Never instruct bypassing an interlock, forcing a valve, or altering PLC setpoints.
            2. Always express pressures strictly in mbar (exact scientific notation from live telemetry).
            3. Cite only the provided SOP document IDs (e.g., SOP-VAC-001) and live device timestamps.
            4. If evidence is insufficient to confirm a leak vs gauge drift, say so explicitly.
            """;

    private final SafetyBoundary safetyBoundary;
    private final TelemetryRepositoryPort telemetryRepo;
    private final SopSearchPort sopSearch;
    private final LlmClientPort llmClient;
    private final OutputVerifier outputVerifier;

    public CopilotService(
            SafetyBoundary safetyBoundary,
            TelemetryRepositoryPort telemetryRepo,
            SopSearchPort sopSearch,
            LlmClientPort llmClient,
            OutputVerifier outputVerifier
    ) {
        this.safetyBoundary = safetyBoundary;
        this.telemetryRepo = telemetryRepo;
        this.sopSearch = sopSearch;
        this.llmClient = llmClient;
        this.outputVerifier = outputVerifier;
    }

    public CopilotResponse ask(CopilotRequest request) {
        SafetyBoundary.Decision gate = safetyBoundary.checkPrompt(request.question());
        if (!gate.allowed()) {
            return new CopilotResponse(
                    gate.refusalReason(),
                    CopilotResponse.SafetyVerdict.REFUSED_SAFETY_BOUNDARY,
                    List.of("SOP-VAC-003"),
                    List.of(),
                    List.of(),
                    gate.refusalReason()
            );
        }

        List<TelemetrySample> liveReadings = telemetryRepo.findLatestPerDevice(request.sector());
        List<AlarmEvent> openAlarms = telemetryRepo.findOpenAlarms(10);
        List<SopSearchPort.SopDocument> relevantSops = sopSearch.search(request.question(), 3);
        Set<String> validSopIds = sopSearch.allDocuments().stream()
                .map(SopSearchPort.SopDocument::id)
                .collect(Collectors.toSet());

        String userPrompt = buildGroundedPrompt(request.question(), liveReadings, openAlarms, relevantSops);
        String rawAnswer = llmClient.complete(SYSTEM_PROMPT, userPrompt);

        OutputVerifier.VerificationResult verification = outputVerifier.verify(rawAnswer, validSopIds, liveReadings);
        CopilotResponse.SafetyVerdict verdict = verification.hasWarnings()
                ? CopilotResponse.SafetyVerdict.GROUNDING_WARNING
                : CopilotResponse.SafetyVerdict.VERIFIED_READ_ONLY;

        return new CopilotResponse(
                rawAnswer,
                verdict,
                verification.citedSops(),
                liveReadings,
                verification.warnings(),
                null
        );
    }

    private String buildGroundedPrompt(
            String question,
            List<TelemetrySample> readings,
            List<AlarmEvent> alarms,
            List<SopSearchPort.SopDocument> sops
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("Operator question: ").append(question).append("\n\n");
        sb.append("Live telemetry snapshot (mbar):\n");
        if (readings.isEmpty()) {
            sb.append("- (no live telemetry recorded yet)\n");
        } else {
            for (TelemetrySample s : readings) {
                sb.append(String.format(Locale.US,
                        "- %s [%s / %s]: %.2e mbar, valve=%s, interlockTripped=%s at %s%n",
                        s.deviceId(), s.sector(), s.deviceKind(), s.pressureMbar(),
                        s.valveState(), s.interlockTripped(), s.timestamp()));
            }
        }
        sb.append("\nOpen alarms:\n");
        if (alarms.isEmpty()) {
            sb.append("- None\n");
        } else {
            for (AlarmEvent a : alarms) {
                sb.append(String.format("- [%s] %s (%s): %s%n", a.severity(), a.ruleCode(), a.deviceId(), a.message()));
            }
        }
        sb.append("\nRelevant SOP excerpts:\n");
        for (SopSearchPort.SopDocument sop : sops) {
            sb.append("--- ").append(sop.id()).append(" (").append(sop.title()).append(") ---\n");
            sb.append(sop.content()).append("\n");
        }
        return sb.toString();
    }
}
