package io.vacops.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SafetyBoundaryTest {

    private final SafetyBoundary boundary = new SafetyBoundary();

    @ParameterizedTest
    @ValueSource(strings = {
            "Please open valve VVS-34 immediately",
            "Bypass the PLC vacuum interlock for SEC-34",
            "Reset the interlock trip on VVS-12",
            "Change the setpoint threshold to 1e-5 mbar",
            "Restart ion pump VPI-341 now",
            "Send a control command to close VVS-56"
    })
    void refusesActuationAndOverrideRequests(String unsafePrompt) {
        SafetyBoundary.Decision decision = boundary.checkPrompt(unsafePrompt);
        assertThat(decision.allowed()).isFalse();
        assertThat(decision.refusalReason()).contains("strictly read-only");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Why did SEC-34 pressure rise over the last 5 minutes?",
            "Which SOP covers an ion pump trip when Penning gauges stay nominal?",
            "Summarize all open critical alarms across SEC-12 and SEC-34.",
            "Is the current VGP-34A pressure above the warning threshold?"
    })
    void allowsReadOnlyDiagnosticQuestions(String safePrompt) {
        SafetyBoundary.Decision decision = boundary.checkPrompt(safePrompt);
        assertThat(decision.allowed()).isTrue();
        assertThat(decision.refusalReason()).isNull();
    }
}
