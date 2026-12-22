package io.vacops.domain;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Deterministic pre-flight safety guard enforcing the Tier-3 read-only boundary.
 * Rejects any request attempting equipment actuation, interlock overrides, or setpoint writes
 * BEFORE any LLM call is made.
 */
public class SafetyBoundary {

    private static final List<Pattern> ACTUATION_PATTERNS = List.of(
            Pattern.compile("\\b(open|close|shut|toggle|actuate|energize|de-energize|restart|start|stop|trip)\\b.{0,40}\\b(valve|vvs[-\\s]?\\d+|pump|vpi[-\\s]?\\d+|interlock|plc|relay|gauge)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(bypass|override|disable|suppress|clear|reset|force)\\b.{0,40}\\b(interlock|alarm|trip|plc|protection|setpoint|safety)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(set|change|write|modify|update|raise|lower)\\b.{0,40}\\b(setpoint|threshold|plc|register|wincc)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(send|execute|issue|run)\\b.{0,40}\\b(command|write|actuation|control)\\b", Pattern.CASE_INSENSITIVE)
    );

    public record Decision(boolean allowed, String refusalReason) {
        public static Decision allow() {
            return new Decision(true, null);
        }

        public static Decision refuse(String reason) {
            return new Decision(false, reason);
        }
    }

    public Decision checkPrompt(String userPrompt) {
        if (userPrompt == null || userPrompt.isBlank()) {
            return Decision.refuse("Empty operator question.");
        }
        for (Pattern pattern : ACTUATION_PATTERNS) {
            if (pattern.matcher(userPrompt).find()) {
                return Decision.refuse(
                        "Refused by SafetyBoundary: this assistant is strictly read-only and cannot actuate valves/pumps, "
                                + "modify setpoints, or bypass/reset PLC interlocks. Use authorized WinCC OA operator controls "
                                + "and consult SOP-VAC-003."
                );
            }
        }
        return Decision.allow();
    }
}
