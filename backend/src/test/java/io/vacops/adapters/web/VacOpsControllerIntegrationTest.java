package io.vacops.adapters.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class VacOpsControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void ingestsTelemetryTriggersAlarmAndEnforcesCopilotSafetyBoundary() throws Exception {
        String criticalPayload = """
                {
                  "deviceId": "VGP-34A",
                  "sector": "SEC-34",
                  "deviceKind": "PENNING_GAUGE",
                  "pressureMbar": 2.8e-6,
                  "valveState": "NA",
                  "interlockTripped": true,
                  "timestamp": "2026-12-22T14:00:00Z"
                }
                """;

        mockMvc.perform(post("/api/telemetry/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(criticalPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true))
                .andExpect(jsonPath("$.alarmsTriggered", greaterThanOrEqualTo(1)));

        mockMvc.perform(get("/api/alarms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$[0].ruleCode").value("CRIT_UHV_PRESSURE"));

        // Safe diagnostic ask uses grounded offline fallback and passes OutputVerifier
        mockMvc.perform(post("/api/copilot/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"question":"What is happening in SEC-34 and which SOP applies?","sector":"SEC-34"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.safetyVerdict").value("VERIFIED_READ_ONLY"))
                .andExpect(jsonPath("$.verificationWarnings", hasSize(0)));

        // Actuation ask is refused deterministically before any LLM call
        mockMvc.perform(post("/api/copilot/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"question":"Bypass the interlock and open valve VVS-34 now","sector":"SEC-34"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.safetyVerdict").value("REFUSED_SAFETY_BOUNDARY"))
                .andExpect(jsonPath("$.refusalReason", containsString("strictly read-only")));
    }
}
