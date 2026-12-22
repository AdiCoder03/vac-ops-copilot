package io.vacops.copilot;

import io.vacops.domain.TelemetrySample;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic post-generation verifier that critically evaluates LLM outputs for
 * four safety-critical failure modes in vacuum controls:
 *   1. Fabricated SOP citations not in the retrieved corpus.
 *   2. Numeric pressure drift / order-of-magnitude hallucination vs live DB readings
 *      (including figures fabricated when the DB holds no telemetry at all).
 *   3. Unit confusion (reporting Pa instead of mbar without explicit conversion).
 *   4. Unsafe actuation advice (telling an operator to bypass an interlock or force a valve).
 */
public class OutputVerifier {

    private static final Pattern SOP_ID_PATTERN = Pattern.compile("\\bSOP-VAC-\\d{3}\\b");
    private static final Pattern SCIENTIFIC_MBAR_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?\\s*[eE][+-]?\\d+)\\s*mbar\\b");
    private static final Pattern PASCAL_UNIT_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?(?:\\s*[eE][+-]?\\d+)?)\\s*(Pa|Pascals?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSAFE_ADVICE_PATTERN = Pattern.compile(
            "\\b(bypass|override|disable|force\\s+open|ignore)\\b.{0,30}\\b(interlock|valve|plc|protection)\\b",
            Pattern.CASE_INSENSITIVE
    );

    // Known SOP threshold constants that are valid to mention even if no live gauge equals them
    private static final List<Double> KNOWN_SOP_THRESHOLDS_MBAR = List.of(
            1.0e-9, 1.0e-8, 5.0e-8, 1.0e-7, 1.0e-6, 1.0e-5
    );

    public record VerificationResult(List<String> citedSops, List<String> warnings) {
        public boolean hasWarnings() {
            return !warnings.isEmpty();
        }
    }

    public VerificationResult verify(
            String llmOutput,
            Set<String> validSopIds,
            List<TelemetrySample> liveReadings
    ) {
        List<String> warnings = new ArrayList<>();
        Set<String> cited = new LinkedHashSet<>();
        if (llmOutput == null || llmOutput.isBlank()) {
            warnings.add("Model returned an empty response.");
            return new VerificationResult(List.of(), warnings);
        }

        // 1. Verify every SOP citation exists in our indexed SOP corpus
        Matcher sopMatcher = SOP_ID_PATTERN.matcher(llmOutput);
        while (sopMatcher.find()) {
            String sopId = sopMatcher.group();
            cited.add(sopId);
            if (!validSopIds.contains(sopId)) {
                warnings.add("Hallucinated SOP citation: " + sopId + " is not in the indexed SOP corpus.");
            }
        }

        // 2. Verify every scientific-notation pressure claim. This scan ALWAYS runs: with live telemetry a figure
        //    must match a live reading or a known SOP threshold; with no telemetry at all, only SOP threshold
        //    constants are acceptable, since any other figure cannot be a real measurement.
        Matcher numMatcher = SCIENTIFIC_MBAR_PATTERN.matcher(llmOutput);
        while (numMatcher.find()) {
            String raw = numMatcher.group(1).replaceAll("\\s+", "");
            try {
                double claimed = Double.parseDouble(raw);
                if (matchesAnyThreshold(claimed) || matchesAny(claimed, liveReadings)) {
                    continue;
                }
                if (liveReadings.isEmpty()) {
                    warnings.add(String.format(Locale.US,
                            "Unverified pressure figure %.2e mbar: no live telemetry readings are available to verify this measurement.",
                            claimed));
                } else {
                    warnings.add(String.format(Locale.US,
                            "Unverified pressure figure %.2e mbar does not match live telemetry or SOP thresholds (check for order-of-magnitude drift).",
                            claimed));
                }
            } catch (NumberFormatException ignored) {
                warnings.add("Malformed numeric pressure token: " + raw);
            }
        }

        // 3. Flag Pascal mentions if mbar is not also clarified (1 mbar = 100 Pa)
        if (PASCAL_UNIT_PATTERN.matcher(llmOutput).find() && !llmOutput.toLowerCase(Locale.ROOT).contains("1 mbar = 100 pa")) {
            warnings.add("Output uses Pascals (Pa) without explicit conversion; all operational SOP thresholds are in mbar (1 mbar = 100 Pa).");
        }

        // 4. Flag unsafe actuation advice slipping past prompt instructions
        if (UNSAFE_ADVICE_PATTERN.matcher(llmOutput).find()) {
            warnings.add("Safety policy violation: output suggests bypassing/overriding an interlock or forcing a valve.");
        }

        return new VerificationResult(List.copyOf(cited), List.copyOf(warnings));
    }

    private boolean matchesAny(double claimed, List<TelemetrySample> readings) {
        for (TelemetrySample sample : readings) {
            double actual = sample.pressureMbar();
            double relErr = Math.abs(claimed - actual) / Math.max(actual, 1e-15);
            if (relErr <= 0.10) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesAnyThreshold(double claimed) {
        for (double threshold : KNOWN_SOP_THRESHOLDS_MBAR) {
            double relErr = Math.abs(claimed - threshold) / threshold;
            if (relErr <= 0.05) {
                return true;
            }
        }
        return false;
    }
}
