# Architecture & Safety Design (`vac-ops-copilot`)

## 1. Control-System Boundary (Why the LLM Is Strictly Read-Only)

In large accelerator vacuum infrastructures (thousands of gauges, pumps, and sector valves spanning >100 km of beamline), operational software sits in distinct reliability tiers:

1. **Tier 0 — PLC / Hardwired Interlocks:** Deterministic, sub-second hardware protection (e.g. closing sector valves on pressure spike to protect neighboring ultra-high-vacuum sectors and beamlines).
2. **Tier 1 — Supervisory SCADA (e.g. WinCC OA):** Operator faceplates, alarm annunciation, controlled state transitions with role-based authorization.
3. **Tier 2 — Streaming & Analytics (`Kafka -> Spring Boot -> TimescaleDB -> Grafana`):** Decoupled high-throughput telemetry ingestion, historical trending, anomaly detection, and diagnostic dashboards. Pushing telemetry via Kafka protects Tier 1 SCADA event managers from heavy ad-hoc analytical queries.
4. **Tier 3 — Advisory LLM Operator Copilot:** Read-only decision support that helps operators correlate multi-sensor alarms, surface the exact governing Standard Operating Procedure (SOP), and summarize recent sector history.

**Hard invariant:** Tier 3 has **zero write path** to Tier 0 or Tier 1. Even if an operator prompt or adversarial text asks to open a valve, clear an interlock, or change a setpoint, `SafetyBoundary` refuses deterministically before the LLM is invoked, and `OutputVerifier` inspects the response afterward.

---

## 2. Hexagonal Backend Design (Java 21 / Spring Boot 3)

The backend separates pure domain logic from infrastructure adapters:

- **`domain/` (zero Spring/DB/HTTP dependencies):**
  - `TelemetrySample`, `AlarmEvent`: immutable Java records.
  - `AlarmEvaluator`: pure threshold + rate-of-rise (`dP/dt`) + interlock-consistency evaluation.
  - `SafetyBoundary`: deterministic pre-flight guard enforcing read-only scope.
- **`ports/`:**
  - `TelemetryRepositoryPort`: time-series reads/writes and alarm queries.
  - `SopSearchPort`: lexical/BM25-style retrieval over versioned Markdown SOPs.
  - `LlmClientPort`: provider-agnostic model interface (HTTP adapter in production; fake/fault-injecting doubles in JUnit 5 evals).
- **`copilot/`:**
  - `CopilotService`: orchestrates `SafetyBoundary` → live telemetry snapshot → SOP retrieval → grounded prompt assembly → `LlmClientPort` → `OutputVerifier`.
  - `OutputVerifier`: checks every LLM output for numerical drift against actual database readings, fabricated SOP citations, unit confusion (`mbar` vs `Pa`), and disallowed actuation directives.

---

## 3. Critical Evaluation of LLM Limitations

LLMs exhibit four well-known failure modes in industrial/scientific operations:
1. **Order-of-magnitude numerical drift** (e.g. reporting `1.2e-9 mbar` when the gauge reads `1.2e-6 mbar` — a 1,000x safety error).
2. **Citation hallucination** (inventing plausible SOP IDs like `SOP-VAC-009` that do not exist).
3. **Unit confusion** (`1 mbar = 100 Pa`; silently mixing units across gauges and procedures).
4. **Overconfident actuation advice** (suggesting operators bypass an active interlock instead of following fault-isolation procedures).

`OutputVerifier` tests for all four deterministically in `backend/src/test/java/io/vacops/copilot/` without calling any live external LLM during CI.
