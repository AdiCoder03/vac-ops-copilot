# vac-ops-copilot

**Accelerator Vacuum Telemetry, Streaming & Safety-Bounded LLM Operator Assistant**

A full-stack reference architecture demonstrating how modern event-driven software engineering (**Java 21 / Spring Boot 3**, **Apache Kafka**, **TimescaleDB**, **React**, **Grafana**) and **safety-bounded Large Language Models** can assist vacuum operations without ever compromising deterministic PLC/SCADA interlocks.

> **Design Principle:** Hard interlocks and equipment actuation belong exclusively in deterministic PLC / SCADA layers (e.g. WinCC OA). The streaming analytics layer and LLM copilot are **strictly read-only**, cite both live telemetry timestamps and Standard Operating Procedures (SOPs), and run every model response through a deterministic post-generation verifier to catch hallucinations, unit mismatches, and unsafe control suggestions.

---

## Architecture

```mermaid
flowchart LR
    Sim["SCADA / PLC Telemetry Simulator<br/>(Penning/Pirani gauges, Ion Pumps, Sector Valves)<br/>Python 3"]
    Kafka["Apache Kafka (KRaft)<br/>topic: vacuum.telemetry"]
    Spring["Java 21 / Spring Boot 3 Backend<br/>Kafka Consumer + Deterministic Alarm Engine<br/>REST & SSE API"]
    TSDB[("TimescaleDB / PostgreSQL<br/>Hypertable + Alarms + Audit")]
    Grafana["Grafana<br/>Pre-provisioned Log-Scale<br/>Vacuum Dashboard"]
    React["React + TypeScript<br/>Operator Console & Alarm Triage"]
    Copilot["Safety-Bounded LLM Copilot<br/>SafetyBoundary (pre-check)<br/>SOP RAG + Live DB Grounding<br/>OutputVerifier (post-check)"]

    Sim -->|JSON events| Kafka
    Kafka --> Spring
    Spring --> TSDB
    TSDB --> Grafana
    Spring -->|REST + SSE| React
    React --> Copilot
    Copilot -->|Read-only SQL| TSDB
```

---

## Key Engineering Highlights

1. **Decoupled SCADA-to-Analytics Streaming:** Simulated vacuum sector telemetry (`SEC-12`, `SEC-34`, `SEC-56`, `SEC-78` — Penning UHV gauges, Pirani roughing gauges, sputter-ion pumps, and sector valves) publishes to Kafka so analytics, Grafana dashboards, and AI queries never load the core control loop.
2. **Deterministic Alarm & Rate-of-Rise Engine (`AlarmEvaluator`):** Pure, testable Java domain logic enforcing UHV warning (`> 1e-8 mbar`), critical (`> 1e-6 mbar`), pressure rate-of-rise (`dP/dt`) leak detection, and valve-interlock mismatch checks.
3. **Critical Evaluation of LLM Outputs (`SafetyBoundary` + `OutputVerifier`):**
   - **Pre-generation `SafetyBoundary`:** Blocks any prompt requesting equipment actuation or interlock overrides (*"open valve VVS-12"*, *"bypass interlock"*, *"reset PLC"*) before an LLM is ever called.
   - **Grounded Context:** Injects exact latest readings (with UTC timestamps and units) plus top-ranked SOP clauses (`docs/sops/*.md`).
   - **Post-generation `OutputVerifier`:** Deterministically parses the LLM's reply and flags:
     - Numeric pressure citations that deviate from actual database readings (e.g. order-of-magnitude / exponent hallucination such as `1e-9 mbar` vs `1e-6 mbar`),
     - Fabricated SOP document IDs not present in the retrieved corpus,
     - Unit confusion (`Pa` vs `mbar` misconversion),
     - Imperative actuation language suggesting direct remote control execution.
   - **4-layer verification coverage, including an empty-telemetry guard:** the pressure scan always runs. When the database holds no readings for the sector, only known SOP threshold constants (e.g. `1.0e-6 mbar`) are accepted; any other figure is flagged as an unverifiable measurement rather than passing unchecked.
4. **Deterministic Testing & CI/CD:** Full JUnit 5 unit + mocked-LLM evaluation suite (`CopilotServiceEvalTest`, `OutputVerifierTest`, `SafetyBoundaryTest`, `AlarmEvaluatorTest`), React TypeScript build/test, Python simulator tests, and GitHub Actions CI.

---

## Quick Start (Docker Compose)

```bash
docker compose up --build
```

| Service | URL |
|---|---|
| React Operator Console | `http://localhost:5173` |
| Spring Boot Backend API & Swagger | `http://localhost:8080/api/sectors/summary` |
| Grafana (Pre-provisioned Dashboard) | `http://localhost:3000` (`admin` / `admin`) |

*(Set `LLM_API_URL` and `LLM_API_KEY` via environment variables to connect an external OpenAI-compatible LLM provider; when unset, the backend uses a deterministic grounded template adapter so the entire stack runs offline with zero external credentials.)*

---

## Zero-Docker Local Demo

No Docker, Kafka, or PostgreSQL needed — just JDK 21, Maven, and Node:

```bash
# Terminal 1 — backend on :8080 (in-memory H2, Kafka listener off, built-in telemetry simulator)
cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=demo

# Terminal 2 — operator console on http://localhost:5173 (proxies /api to :8080)
cd frontend && npm install && npm run dev
```

The `demo` profile seeds all four sectors (Penning gauge, ion pump, sector valve each) at startup and ticks every 3 s. About 30 s after startup, and every 2 minutes after that, `SEC-34` develops a transient leak: pressure climbs past `1e-6 mbar`, `CRIT_UHV_PRESSURE` / `RAPID_PRESSURE_RISE` alarms fire, the sector valve closes on interlock, and the sector then pumps back down to baseline. Data lives in memory and is discarded on shutdown; Grafana is not part of this mode.

For a step-by-step tour with `curl` commands (telemetry, alarms, a grounded copilot query, an actuation refusal, and the verifier's failure-mode checks), see [`docs/DEMO_WALKTHROUGH.md`](docs/DEMO_WALKTHROUGH.md).

---

## Running Tests Locally

```bash
# 1. Vacuum telemetry simulator (Python 3 stdlib)
python3 -m unittest discover -s simulator -v

# 2. Java 21 / Spring Boot 3 backend + deterministic LLM safety/hallucination eval suite
cd backend && mvn test

# 3. React + TypeScript operator console
cd frontend && npm ci && npm run build && npm test
```

## Project Structure

- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) — Control-system boundary design, Kafka partitioning, and LLM evaluation strategy
- [`docs/DEMO_WALKTHROUGH.md`](docs/DEMO_WALKTHROUGH.md) — Zero-Docker demo tour with `curl` commands and the `OutputVerifier` failure-mode checks
- [`docs/sops/`](docs/sops/) — Vacuum Standard Operating Procedures indexed by the copilot
- [`simulator/`](simulator/) — Deterministic & real-time vacuum sector telemetry generator
- [`backend/`](backend/) — Java 21 / Spring Boot 3 hexagonal services, Kafka consumer, TimescaleDB schema, and LLM verification suite
- [`frontend/`](frontend/) — React + TypeScript live operator console
- [`infra/grafana/`](infra/grafana/) — Pre-provisioned TimescaleDB datasource and vacuum operations dashboard
