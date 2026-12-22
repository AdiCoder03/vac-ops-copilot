package io.vacops.copilot;

import io.vacops.domain.TelemetrySample;
import java.util.List;

public record CopilotResponse(
        String answer,
        SafetyVerdict safetyVerdict,
        List<String> citedSops,
        List<TelemetrySample> liveReadingsUsed,
        List<String> verificationWarnings,
        String refusalReason
) {
    public enum SafetyVerdict {
        VERIFIED_READ_ONLY,
        GROUNDING_WARNING,
        REFUSED_SAFETY_BOUNDARY
    }
}
