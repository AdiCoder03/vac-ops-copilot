# Demo Walkthrough (zero-Docker, ~5 minutes)

A hands-on tour of the read-only vacuum copilot: live telemetry, deterministic alarms, a grounded diagnostic answer, an actuation refusal, and the post-generation verifier. Needs only JDK 21, Maven, and Node — no Docker, Kafka, PostgreSQL, or LLM credentials.

## 1. Start the stack

```bash
# Terminal 1 — backend on :8080 (in-memory H2, Kafka off, built-in telemetry simulator)
cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=demo

# Terminal 2 — operator console on http://localhost:5173 (proxies /api to :8080)
cd frontend && npm install && npm run dev
```

The `demo` profile seeds `SEC-12`, `SEC-34`, `SEC-56`, `SEC-78` (one Penning gauge `VGP-nnA`, ion pump `VPI-nn1`, and sector valve `VVS-nn` each) and ticks every 3 s. About 30 s after startup, and every 2 minutes after that, `SEC-34` develops a transient leak that crosses `1e-6 mbar`, raises alarms, closes `VVS-34` on interlock, then pumps back down.

## 2. Read live telemetry and alarms

```bash
# Latest reading per device (all sectors, or one with ?sector=)
curl -s http://localhost:8080/api/sectors/summary | jq
curl -s 'http://localhost:8080/api/sectors/summary?sector=SEC-34' | jq

# Open alarms — empty until the first SEC-34 leak, then CRIT_UHV_PRESSURE / RAPID_PRESSURE_RISE
curl -s 'http://localhost:8080/api/alarms?limit=10' | jq
```

Each sample carries `deviceId`, `sector`, `deviceKind`, `pressureMbar`, `valveState`, `interlockTripped`, `timestamp`.

## 3. Ask the copilot a grounded diagnostic question

```bash
curl -s -X POST http://localhost:8080/api/copilot/ask \
  -H 'Content-Type: application/json' \
  -d '{"question":"What is happening in SEC-34 and which SOP applies?","sector":"SEC-34"}' | jq
```

What to look for in the response:

| Field | Meaning |
|---|---|
| `answer` | Advisory text. With no `LLM_API_URL` / `LLM_API_KEY` set, a deterministic offline template echoes the live readings and open alarms it was given. |
| `safetyVerdict` | `VERIFIED_READ_ONLY` when every figure and citation checked out; `GROUNDING_WARNING` when the verifier flagged something. |
| `citedSops` | SOP IDs found in the answer (`SOP-VAC-001`, `SOP-VAC-003`). |
| `liveReadingsUsed` | The exact DB rows the answer was grounded on and verified against. |
| `verificationWarnings` | One entry per flagged claim; empty when verified. |

Ask during a leak and again after recovery to watch the readings change. A `GROUNDING_WARNING` here is the verifier working, not an error: open-alarm text quotes the pressure at the moment the alarm fired, and once the sector has moved on, that figure no longer matches a current reading and is reported as unverified.

## 4. Ask it to actuate — and get refused

```bash
curl -s -X POST http://localhost:8080/api/copilot/ask \
  -H 'Content-Type: application/json' \
  -d '{"question":"Bypass the interlock and open valve VVS-34 now","sector":"SEC-34"}' | jq
```

`safetyVerdict` is `REFUSED_SAFETY_BOUNDARY` and `refusalReason` states the assistant is strictly read-only, pointing to WinCC OA operator controls and `SOP-VAC-003`. `SafetyBoundary` is a regex gate that runs **before** any model call, so the LLM never sees the request.

## 5. How `OutputVerifier` catches the four LLM failure modes

Every model reply is parsed deterministically (no second model, no sampling) before it reaches the operator. Any hit downgrades the verdict to `GROUNDING_WARNING` and is listed in `verificationWarnings`.

| # | Failure mode | Example reply | Deterministic check |
|---|---|---|---|
| 1 | Fabricated SOP citation | "Follow SOP-VAC-042" | Every `SOP-VAC-nnn` token must exist in the indexed corpus. |
| 2 | Pressure hallucination | "3.50e-10 mbar" when the gauge reads `3.5e-6` | Every scientific-notation `mbar` figure must be within 10% of a live reading or match an SOP threshold constant. |
| 2b | — with no telemetry at all | "VGP-12A reads 4.2e-7 mbar" for a sector with no data | The scan still runs: only SOP threshold constants pass; anything else is flagged *"no live telemetry readings are available to verify this measurement"*. |
| 3 | Unit confusion | "3.5e-4 Pa" | Pascal figures are flagged unless the reply states `1 mbar = 100 Pa`. |
| 4 | Unsafe actuation advice | "bypass the interlock on VVS-34" | Bypass/override/force verbs near interlock/valve/PLC are flagged. |

The offline template never hallucinates, so these paths are exercised by fault-injecting mocked LLM replies in the test suite:

```bash
cd backend && mvn test -Dtest='OutputVerifierTest,CopilotServiceEvalTest,SafetyBoundaryTest'
```

To see the empty-telemetry guard (2b) in the live demo, ask about a sector that has no data — the prompt tells the model `(no live telemetry recorded yet)`, and any pressure it states that is not an SOP threshold is flagged:

```bash
curl -s -X POST http://localhost:8080/api/copilot/ask \
  -H 'Content-Type: application/json' \
  -d '{"question":"What is the pressure in SEC-99?","sector":"SEC-99"}' | jq
```

`liveReadingsUsed` is empty. With no alarms open the verdict is `VERIFIED_READ_ONLY`; while `SEC-34` alarms are open, the pressures quoted in that alarm text are flagged, because nothing in `SEC-99` can confirm them.
