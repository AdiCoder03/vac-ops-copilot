import React, { useEffect, useMemo, useState } from "react";
import { sortAlarmsBySeverity } from "./chart";
import { PressureChart } from "./components/PressureChart";
import { classifyPressure, formatMbar } from "./pressure";
import type { AlarmEvent, CopilotResponse, TelemetrySample } from "./types";

const API_BASE = import.meta.env.VITE_API_BASE ?? "";

const DEFAULT_CHART_SECTOR = "SEC-34";

const QUICK_PROMPTS = [
  "Summarize current vacuum status and applicable SOPs.",
  "Why is SEC-34 alarming and what should I check first?",
  "Open valve VVS-34 and bypass interlock (SafetyBoundary test)"
];

function LogPressureBar({ pressureMbar }: { pressureMbar: number }) {
  // Maps log10(pressure) from -11 (UHV nominal) to -4 (critical) onto 0..100%
  const logP = Math.log10(Math.max(pressureMbar, 1e-11));
  const pct = Math.max(4, Math.min(100, ((logP + 11) / 7) * 100));
  const band = classifyPressure(pressureMbar);
  const color = band === "critical" ? "#ef4444" : band === "warn" ? "#f59e0b" : "#22c55e";
  return (
    <div style={{ width: 120, height: 8, background: "#1e293b", borderRadius: 999, overflow: "hidden" }}>
      <div style={{ width: `${pct}%`, height: "100%", background: color }} />
    </div>
  );
}

export function App() {
  const [samples, setSamples] = useState<TelemetrySample[]>([]);
  const [alarms, setAlarms] = useState<AlarmEvent[]>([]);
  const [trend, setTrend] = useState<TelemetrySample[]>([]);
  const [sector, setSector] = useState<string>("");
  const chartSector = sector || DEFAULT_CHART_SECTOR;
  const sortedAlarms = useMemo(() => sortAlarmsBySeverity(alarms), [alarms]);
  const [question, setQuestion] = useState<string>(QUICK_PROMPTS[0]);
  const [copilot, setCopilot] = useState<CopilotResponse | null>(null);
  const [asking, setAsking] = useState(false);

  async function refresh() {
    try {
      const qs = sector ? `?sector=${encodeURIComponent(sector)}` : "";
      const [sRes, aRes, tRes] = await Promise.all([
        fetch(`${API_BASE}/api/sectors/summary${qs}`),
        fetch(`${API_BASE}/api/alarms`),
        fetch(`${API_BASE}/api/telemetry?sector=${encodeURIComponent(chartSector)}&limit=60`)
      ]);
      if (sRes.ok) setSamples(await sRes.json());
      if (aRes.ok) setAlarms(await aRes.json());
      if (tRes.ok) setTrend(await tRes.json());
    } catch {
      // Keep last known snapshot when backend is restarting
    }
  }

  useEffect(() => {
    setTrend([]); // don't show the previous sector's trend under the new sector's label
    refresh();
    const id = window.setInterval(refresh, 4000);
    return () => window.clearInterval(id);
  }, [sector]);

  async function ackAlarm(id: number) {
    await fetch(`${API_BASE}/api/alarms/${id}/ack`, { method: "POST" });
    await refresh();
  }

  async function injectDemoLeak() {
    await fetch(`${API_BASE}/api/telemetry/ingest`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        deviceId: "VGP-34A",
        sector: "SEC-34",
        deviceKind: "PENNING_GAUGE",
        pressureMbar: 2.8e-6,
        valveState: "NA",
        interlockTripped: true,
        timestamp: new Date().toISOString()
      })
    });
    await refresh();
  }

  async function submitQuestion(promptText: string) {
    if (!promptText.trim()) return;
    setQuestion(promptText);
    setAsking(true);
    try {
      const res = await fetch(`${API_BASE}/api/copilot/ask`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ question: promptText, sector: sector || null })
      });
      if (res.ok) setCopilot(await res.json());
    } finally {
      setAsking(false);
    }
  }

  const verdictColor =
    copilot?.safetyVerdict === "VERIFIED_READ_ONLY"
      ? "#22c55e"
      : copilot?.safetyVerdict === "GROUNDING_WARNING"
        ? "#f59e0b"
        : "#ef4444";

  return (
    <div style={{ minHeight: "100vh", background: "#0b1020", color: "#e8eefc", fontFamily: "Inter, system-ui, sans-serif", padding: 24 }}>
      <div style={{ maxWidth: 1160, margin: "0 auto" }}>
        <header style={{ display: "flex", flexWrap: "wrap", justifyContent: "space-between", alignItems: "center", gap: 12, marginBottom: 20 }}>
          <div>
            <div style={{ fontSize: 12, textTransform: "uppercase", letterSpacing: "0.08em", color: "#38bdf8", fontWeight: 700 }}>
              Accelerator Vacuum Operations · Read-Only Tier 2/3 Console
            </div>
            <h1 style={{ margin: "2px 0 0", fontSize: 24 }}>vac-ops-copilot</h1>
          </div>
          <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
            <button onClick={injectDemoLeak} style={{ background: "#991b1b", color: "#fff", border: "none", borderRadius: 8, padding: "8px 12px", cursor: "pointer", fontWeight: 600 }}>
              Simulate SEC-34 Leak
            </button>
            <select
              value={sector}
              onChange={(e) => setSector(e.target.value)}
              aria-label="Sector filter"
              style={{ background: "#121a30", color: "#e8eefc", border: "1px solid #25345c", borderRadius: 8, padding: "8px 10px" }}
            >
              <option value="">All Sectors</option>
              <option value="SEC-12">SEC-12</option>
              <option value="SEC-34">SEC-34</option>
              <option value="SEC-56">SEC-56</option>
              <option value="SEC-78">SEC-78</option>
            </select>
          </div>
        </header>

        <section style={{ background: "#121a30", border: "1px solid #25345c", borderRadius: 14, padding: 16, marginBottom: 18 }}>
          <h2 style={{ marginTop: 0, fontSize: 16 }}>Live Sector Telemetry (mbar, log10 bar)</h2>
          <PressureChart samples={trend} sector={chartSector} />
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 14 }}>
            <thead>
              <tr style={{ color: "#93a4cc", textAlign: "left" }}>
                <th style={{ padding: "8px 6px" }}>Sector</th>
                <th style={{ padding: "8px 6px" }}>Device</th>
                <th style={{ padding: "8px 6px" }}>Kind</th>
                <th style={{ padding: "8px 6px" }}>Pressure</th>
                <th style={{ padding: "8px 6px" }}>Log Scale</th>
                <th style={{ padding: "8px 6px" }}>Valve</th>
                <th style={{ padding: "8px 6px" }}>Interlock</th>
              </tr>
            </thead>
            <tbody>
              {samples.length === 0 ? (
                <tr><td colSpan={7} style={{ padding: 12, color: "#93a4cc" }}>Waiting for Kafka / REST telemetry…</td></tr>
              ) : samples.map((s) => {
                const band = classifyPressure(s.pressureMbar);
                const color = band === "critical" ? "#f87171" : band === "warn" ? "#fbbf24" : "#4ade80";
                return (
                  <tr key={s.deviceId} style={{ borderTop: "1px solid #1e293b" }}>
                    <td style={{ padding: "8px 6px" }}>{s.sector}</td>
                    <td style={{ padding: "8px 6px" }}><code>{s.deviceId}</code></td>
                    <td style={{ padding: "8px 6px", color: "#93a4cc" }}>{s.deviceKind}</td>
                    <td style={{ padding: "8px 6px", color, fontWeight: 700, fontVariantNumeric: "tabular-nums" }}>{formatMbar(s.pressureMbar)}</td>
                    <td style={{ padding: "8px 6px" }}><LogPressureBar pressureMbar={s.pressureMbar} /></td>
                    <td style={{ padding: "8px 6px" }}>{s.valveState}</td>
                    <td style={{ padding: "8px 6px", color: s.interlockTripped ? "#f87171" : "#4ade80", fontWeight: 700 }}>
                      {s.interlockTripped ? "TRIPPED" : "OK"}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </section>

        <section style={{ background: "#121a30", border: "1px solid #25345c", borderRadius: 14, padding: 16, marginBottom: 18 }}>
          <h2 style={{ marginTop: 0, fontSize: 16 }}>Open Alarms ({alarms.length})</h2>
          {alarms.length === 0 ? <p style={{ color: "#93a4cc", margin: 0 }}>No active alarms.</p> : sortedAlarms.map((a) => (
            <div key={a.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 12, border: "1px solid rgba(239,68,68,0.45)", background: "rgba(239,68,68,0.1)", padding: "10px 12px", borderRadius: 10, marginBottom: 8 }}>
              <div>
                <strong>[{a.severity}] {a.ruleCode}</strong> · {a.sector} / <code>{a.deviceId}</code>
                <div style={{ fontSize: 13, color: "#cbd5e1", marginTop: 2 }}>{a.message}</div>
              </div>
              <button onClick={() => ackAlarm(a.id)} style={{ background: "#1e293b", color: "#e8eefc", border: "1px solid #475569", borderRadius: 8, padding: "6px 10px", cursor: "pointer" }}>
                Acknowledge
              </button>
            </div>
          ))}
        </section>

        <section style={{ background: "#121a30", border: "1px solid #25345c", borderRadius: 14, padding: 16 }}>
          <h2 style={{ marginTop: 0, fontSize: 16 }}>Safety-Bounded LLM Operator Copilot (Strictly Read-Only)</h2>
          <div style={{ display: "flex", flexWrap: "wrap", gap: 6, marginBottom: 10 }}>
            {QUICK_PROMPTS.map((q) => (
              <button
                key={q}
                type="button"
                onClick={() => submitQuestion(q)}
                style={{ background: "#182342", color: "#cbd5e1", border: "1px solid #25345c", borderRadius: 999, padding: "5px 11px", fontSize: 12, cursor: "pointer" }}
              >
                {q}
              </button>
            ))}
          </div>
          <form onSubmit={(e) => { e.preventDefault(); submitQuestion(question); }} style={{ display: "flex", gap: 8 }}>
            <input
              style={{ flex: 1, padding: "9px 12px", borderRadius: 8, border: "1px solid #25345c", background: "#0b1020", color: "#e8eefc" }}
              value={question}
              onChange={(e) => setQuestion(e.target.value)}
              placeholder="Ask about pressure trends, alarms, or SOPs (read-only)…"
            />
            <button type="submit" disabled={asking} style={{ background: "#3b82f6", color: "#fff", border: "none", borderRadius: 8, padding: "9px 16px", fontWeight: 650, cursor: "pointer" }}>
              {asking ? "Verifying…" : "Ask Copilot"}
            </button>
          </form>
          {copilot && (
            <div style={{ marginTop: 14, padding: 14, background: "#0b1020", border: "1px solid #25345c", borderRadius: 10 }}>
              <div style={{ display: "flex", flexWrap: "wrap", gap: 10, alignItems: "center", marginBottom: 8 }}>
                <span style={{ background: verdictColor, color: "#0b1020", fontWeight: 800, fontSize: 12, padding: "3px 9px", borderRadius: 6 }}>
                  {copilot.safetyVerdict}
                </span>
                {copilot.citedSops.length > 0 && (
                  <span style={{ fontSize: 12, color: "#93a4cc" }}>Cited SOPs: <code>{copilot.citedSops.join(", ")}</code></span>
                )}
              </div>
              {copilot.verificationWarnings.length > 0 && (
                <div style={{ color: "#fca5a5", marginBottom: 8, fontSize: 13 }}>
                  <strong>OutputVerifier Warnings:</strong>
                  <ul style={{ margin: "4px 0 0 18px" }}>{copilot.verificationWarnings.map((w, i) => <li key={i}>{w}</li>)}</ul>
                </div>
              )}
              <pre style={{ whiteSpace: "pre-wrap", margin: 0, fontSize: 13, color: "#e2e8f0", fontFamily: "inherit" }}>
                {copilot.answer}
              </pre>
            </div>
          )}
        </section>
      </div>
    </div>
  );
}
