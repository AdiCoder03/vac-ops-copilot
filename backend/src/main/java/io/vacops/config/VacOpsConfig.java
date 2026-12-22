package io.vacops.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.vacops.adapters.llm.HttpLlmClientAdapter;
import io.vacops.copilot.CopilotService;
import io.vacops.copilot.MarkdownSopRetriever;
import io.vacops.copilot.OutputVerifier;
import io.vacops.domain.AlarmEvaluator;
import io.vacops.domain.SafetyBoundary;
import io.vacops.ports.LlmClientPort;
import io.vacops.ports.SopSearchPort;
import io.vacops.ports.TelemetryRepositoryPort;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class VacOpsConfig {

    @Bean
    public AlarmEvaluator alarmEvaluator() {
        return new AlarmEvaluator();
    }

    @Bean
    public SafetyBoundary safetyBoundary() {
        return new SafetyBoundary();
    }

    @Bean
    public OutputVerifier outputVerifier() {
        return new OutputVerifier();
    }

    @Bean
    public SopSearchPort sopSearchPort(@Value("${vacops.sops-dir:../docs/sops}") String sopsDir) {
        return new MarkdownSopRetriever(Path.of(sopsDir));
    }

    @Bean
    public LlmClientPort llmClientPort(
            @Value("${vacops.llm.api-url:}") String apiUrl,
            @Value("${vacops.llm.api-key:}") String apiKey,
            @Value("${vacops.llm.model:gpt-4o-mini}") String model,
            ObjectMapper objectMapper
    ) {
        return new HttpLlmClientAdapter(apiUrl, apiKey, model, objectMapper);
    }

    @Bean
    public CopilotService copilotService(
            SafetyBoundary safetyBoundary,
            TelemetryRepositoryPort telemetryRepo,
            SopSearchPort sopSearch,
            LlmClientPort llmClient,
            OutputVerifier outputVerifier
    ) {
        return new CopilotService(safetyBoundary, telemetryRepo, sopSearch, llmClient, outputVerifier);
    }
}
