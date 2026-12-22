package io.vacops.ports;

/**
 * Hexagonal port isolating LLM providers from core copilot orchestration.
 * Production uses an HTTP adapter configured via environment variables;
 * tests inject deterministic fakes & fault-injecting doubles.
 */
public interface LlmClientPort {
    String complete(String systemPrompt, String userPrompt);
}
