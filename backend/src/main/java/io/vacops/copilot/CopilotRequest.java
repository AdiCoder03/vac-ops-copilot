package io.vacops.copilot;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CopilotRequest(
        @NotBlank @Size(max = 1000) String question,
        @Size(max = 32) String sector
) {}
