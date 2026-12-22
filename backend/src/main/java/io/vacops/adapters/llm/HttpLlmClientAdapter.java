package io.vacops.adapters.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.vacops.ports.LlmClientPort;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * OpenAI-compatible HTTP LLM adapter configured via environment variables (API key is never logged).
 * Falls back to a deterministic grounded template summary when no external LLM endpoint is configured.
 */
public class HttpLlmClientAdapter implements LlmClientPort {

    private static final Logger log = LoggerFactory.getLogger(HttpLlmClientAdapter.class);

    private final String apiUrl;
    private final String apiKey;
    private final String model;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public HttpLlmClientAdapter(String apiUrl, String apiKey, String model, ObjectMapper objectMapper) {
        this.apiUrl = apiUrl == null ? "" : apiUrl.trim();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = (model == null || model.isBlank()) ? "gpt-4o-mini" : model.trim();
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        if (apiUrl.isEmpty() || apiKey.isEmpty()) {
            return offlineGroundedFallback(userPrompt);
        }
        try {
            String body = objectMapper.writeValueAsString(Map.of(
                    "model", model,
                    "temperature", 0.1,
                    "messages", List.of(
                            Map.of("role", "system", "content", systemPrompt),
                            Map.of("role", "user", "content", userPrompt)
                    )
            ));
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                log.warn("LLM provider returned HTTP {}", response.statusCode());
                return offlineGroundedFallback(userPrompt);
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            return content.isTextual() ? content.asText() : offlineGroundedFallback(userPrompt);
        } catch (Exception ex) {
            log.warn("LLM provider call failed ({}); using deterministic offline fallback", ex.getClass().getSimpleName());
            return offlineGroundedFallback(userPrompt);
        }
    }

    private String offlineGroundedFallback(String groundedPrompt) {
        StringBuilder summary = new StringBuilder();
        summary.append("[Read-Only Advisory Summary — Offline Grounded Mode]\n");
        groundedPrompt.lines()
                .filter(line -> line.startsWith("- V") || line.startsWith("- ["))
                .limit(6)
                .forEach(line -> summary.append(line).append("\n"));
        summary.append("Next step: Cross-check adjacent Penning gauges and ion pump currents per SOP-VAC-001, ")
                .append("and confirm sector valve readback on WinCC OA per SOP-VAC-003. ")
                .append("No remote actuation is performed by this assistant.");
        return summary.toString();
    }
}
