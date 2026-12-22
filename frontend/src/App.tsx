import React, { useEffect, useState } from "react";
import { classifyPressure, formatMbar } from "./pressure";
import type { AlarmEvent, CopilotResponse, TelemetrySample } from "./types";

const API_BASE = import.meta.env.VITE_API_BASE ?? "";

export function App() {
  const [samples, setSamples] = useState<TelemetrySample[]>([]);
  const [alarms, setAlarms] = useState<AlarmEvent[]>([]);
  const [sector, setSector] = useState<string>("");
  const [question, setQuestion] = useState<string>("Summarize current vacuum status and applicable SOPs.");
  const [copilot, setCopilot] = useState<CopilotResponse | null>(null);
  const [asking, setAsking] = useState(false);

  async function refresh() {
    try {
      const qs = sector ? `?sector=${encodeURIComponent(sector)}` : "";
      const [sRes, aRes] = await Promise.all([
        fetch(`${API_BASE}/api/sectors/summary${qs}`),
        fetch(`${API_BASE}/api/alarms`)
      ]);
      if (sRes.ok) setSamples(await sRes.json());
      if (aRes.ok) setAlarms(await aRes.json());
    } catch {
      // Keep last known snapshot when backend is restarting
    }
  }

  useEffect(() => {
    refresh();
    const id = window.setInterval(refresh, 4000);
    return () => window.clearInterval(id);
  }, [sector]);

  async function ackAlarm(id: number) {
    await fetch(`${API_BASE}/api/alarms/${id}/ack`, { method: "POST" });
    await refresh();
  }

  async function askCopilot(e: React.FormEvent) {
    e.preventDefault();
    if (!question.trim()) return;
    setAsking(true);
    try {
      const res = await fetch(`${API_BASE}/api/copilot/ask`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ question, sector: sector || null })
      });
      if (res.ok) setCopilot(await res.json());
    } finally {
      setAsking(false);
    }
  }

  return (
    <div style={{ fontFamily: "system-ui, sans-serif", maxWidth: 1120, margin: "0 auto", padding: 20 }}>
      <header style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 20 }}>
        <div>
          <h1 style={{ margin: 0 }}>vac-ops-copilot</h1>
          <small>Accelerator Vacuum Telemetry & Safety-Bounded Read-Only Operator Assistant</small>
        </div>
        <select value={sector} onChange={(e) => setSector(e.target.value)} aria-label="Sector filter">
          <option value="">All Sectors</option>
          <option value="SEC-12">SEC-12</option>
          <option value="SEC-34">SEC-34</option>
          <option value="SEC-56">SEC-56</option>
          <option value="SEC-78">SEC-78</option>
        </select>
      </header>

      <section style={{ marginBottom: 24 }}>
        <h2>Live Sector Telemetry (mbar)</h2>
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead>
            <tr>
              <th align="left">Sector</th>
              <th align="left">Device</th>
              <th align="left">Kind</th>
              <th align="left">Pressure</th>
              <th align="left">Valve</th>
              <th align="left">Interlock</th>
            </tr>
          </thead>
          <tbody>
            {samples.map((s) => {
              const band = classifyPressure(s.pressureMbar);
              const color = band === "critical" ? "#dc2626" : band === "warn" ? "#d97706" : "#15803d";
              return (
                <tr key={s.deviceId} style={{ borderTop: "1px solid #e5e7eb" }}>
                  <td>{s.sector}</td>
                  <td><code>{s.deviceId}</code></td>
                  <td>{s.deviceKind}</td>
                  <td style={{ color, fontWeight: 700 }}>{formatMbar(s.pressureMbar)}</td>
                  <td>{s.valveState}</td>
                  <td>{s.interlockTripped ? "TRIPPED" : "OK"}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </section>

      <section style={{ marginBottom: 24 }}>
        <h2>Open Alarms ({alarms.length})</h2>
        {alarms.length === 0 ? <p>No active alarms.</p> : alarms.map((a) => (
          <div key={a.id} style={{ border: "1px solid #fca5a5", padding: 10, borderRadius: 8, marginBottom: 8 }}>
            <strong>[{a.severity}] {a.ruleCode}</strong> — {a.sector} / {a.deviceId}: {a.message}
            <button style={{ marginLeft: 12 }} onClick={() => ackAlarm(a.id)}>Acknowledge</button>
          </div>
        ))}
      </section>

      <section style={{ border: "1px solid #cbd5e1", borderRadius: 10, padding: 16 }}>
        <h2 style={{ marginTop: 0 }}>Safety-Bounded LLM Operator Copilot (Read-Only)</h2>
        <form onSubmit={askCopilot} style={{ display: "flex", gap: 8 }}>
          <input
            style={{ flex: 1, padding: 8 }}
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            placeholder="Ask about pressure trends, alarms, or SOPs (read-only)..."
          />
          <button type="submit" disabled={asking}>{asking ? "Checking..." : "Ask Copilot"}</button>
        </form>
        {copilot && (
          <div style={{ marginTop: 14 }}>
            <div><strong>Safety Verdict:</strong> <code>{copilot.safetyVerdict}</code></div>
            {copilot.citedSops.length > 0 && (
              <div><strong>Cited SOPs:</strong> {copilot.citedSops.join(", ")}</div>
            )}
            {copilot.verificationWarnings.length > 0 && (
              <div style={{ color: "#b91c1c", marginTop: 6 }}>
                <strong>OutputVerifier Warnings:</strong>
                <ul>{copilot.verificationWarnings.map((w, i) => <li key={i}>{w}</li>)}</ul>
              </div>
            )}
            <pre style={{ whiteSpace: "pre-wrap", background: "#f8fafc", padding: 12, borderRadius: 8 }}>
              {copilot.answer}
            </pre>
          </div>
        )}
      </section>
    </div>
  );
}
