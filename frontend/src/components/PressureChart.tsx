import React, { useMemo, useState } from "react";
import { buildChartPoints, pressureToY } from "../chart";
import { formatMbar } from "../pressure";
import type { TelemetrySample } from "../types";

// Fixed viewBox; the SVG scales to its container width.
const VIEW_W = 720;
const VIEW_H = 260;
const MARGIN = { top: 16, right: 96, bottom: 28, left: 62 };
const PLOT_W = VIEW_W - MARGIN.left - MARGIN.right;
const PLOT_H = VIEW_H - MARGIN.top - MARGIN.bottom;

const INK_SECONDARY = "#93a4cc";
const GRID = "#1e293b";
const AXIS = "#25345c";
const SERIES = "#38bdf8";
const SURFACE = "#121a30";

const TICKS = [1e-10, 1e-8, 1e-6, 1e-4];
const THRESHOLDS = [
  { value: 1e-8, label: "WARN", color: "#f59e0b", ink: "#fbbf24" },
  { value: 1e-6, label: "INTERLOCK", color: "#ef4444", ink: "#f87171" }
];

function tickLabel(value: number): string {
  return `1e${Math.round(Math.log10(value))}`;
}

function clock(timestamp: string): string {
  return new Date(timestamp).toLocaleTimeString([], { hour12: false });
}

export function PressureChart({ samples, sector }: { samples: TelemetrySample[]; sector: string }) {
  const [hoverIndex, setHoverIndex] = useState<number | null>(null);

  // One line per chart: when a sector has several Penning gauges, follow the one that reported last.
  const { points, deviceId } = useMemo(() => {
    const all = buildChartPoints(samples, PLOT_W, PLOT_H);
    if (all.length === 0) return { points: all, deviceId: null as string | null };
    const latestDevice = all[all.length - 1].sample.deviceId;
    return {
      points: buildChartPoints(samples.filter((s) => s.deviceId === latestDevice), PLOT_W, PLOT_H),
      deviceId: latestDevice
    };
  }, [samples]);

  const hovered = hoverIndex !== null && hoverIndex < points.length ? points[hoverIndex] : null;
  const last = points[points.length - 1];

  function onPointerMove(e: React.PointerEvent<SVGRectElement>) {
    if (points.length === 0) return;
    const box = e.currentTarget.getBoundingClientRect();
    const x = ((e.clientX - box.left) / box.width) * PLOT_W;
    let nearest = 0;
    for (let i = 1; i < points.length; i++) {
      if (Math.abs(points[i].x - x) < Math.abs(points[nearest].x - x)) nearest = i;
    }
    setHoverIndex(nearest);
  }

  const tooltipW = 150;
  const tooltipX = hovered ? Math.min(Math.max(hovered.x - tooltipW / 2, 0), PLOT_W - tooltipW) : 0;
  const tooltipY = hovered ? (hovered.y > 52 ? hovered.y - 46 : hovered.y + 12) : 0;

  return (
    <figure style={{ margin: "0 0 14px" }}>
      <figcaption style={{ fontSize: 13, color: INK_SECONDARY, marginBottom: 6 }}>
        Penning gauge pressure trend · {sector}
        {deviceId && <> · <code>{deviceId}</code></>}
        {last && <> · latest <strong style={{ color: "#e8eefc", fontVariantNumeric: "tabular-nums" }}>{formatMbar(last.sample.pressureMbar)}</strong></>}
      </figcaption>
      <svg
        viewBox={`0 0 ${VIEW_W} ${VIEW_H}`}
        role="img"
        aria-label={`Log-scale pressure trend for ${sector}, 1e-11 to 1e-4 mbar, with WARN at 1e-8 and INTERLOCK at 1e-6 mbar`}
        style={{ display: "block", width: "100%", height: "auto", fontFamily: "inherit" }}
      >
        <g transform={`translate(${MARGIN.left},${MARGIN.top})`}>
          {TICKS.map((t) => {
            const y = pressureToY(t, PLOT_H);
            return (
              <g key={t}>
                <line x1={0} x2={PLOT_W} y1={y} y2={y} stroke={GRID} strokeWidth={1} />
                <line x1={-5} x2={0} y1={y} y2={y} stroke={AXIS} strokeWidth={1} />
                <text x={-9} y={y} dy="0.32em" textAnchor="end" fontSize={11} fill={INK_SECONDARY} style={{ fontVariantNumeric: "tabular-nums" }}>
                  {tickLabel(t)}
                </text>
              </g>
            );
          })}
          <text x={-MARGIN.left + 2} y={-4} fontSize={10} fill={INK_SECONDARY}>mbar (log10)</text>
          <line x1={0} x2={0} y1={0} y2={PLOT_H} stroke={AXIS} strokeWidth={1} />
          <line x1={0} x2={PLOT_W} y1={PLOT_H} y2={PLOT_H} stroke={AXIS} strokeWidth={1} />

          {THRESHOLDS.map((th) => {
            const y = pressureToY(th.value, PLOT_H);
            return (
              <g key={th.label}>
                <line x1={0} x2={PLOT_W} y1={y} y2={y} stroke={th.color} strokeWidth={1.25} strokeDasharray="6 4" />
                <text x={PLOT_W + 8} y={y - 2} fontSize={11} fontWeight={700} fill={th.ink}>{th.label}</text>
                <text x={PLOT_W + 8} y={y + 11} fontSize={10} fill={INK_SECONDARY}>{tickLabel(th.value)} mbar</text>
              </g>
            );
          })}

          {points.length === 0 ? (
            <text x={PLOT_W / 2} y={PLOT_H / 2} textAnchor="middle" fontSize={13} fill={INK_SECONDARY}>
              Waiting for Penning gauge readings from {sector}…
            </text>
          ) : (
            <>
              <polyline
                points={points.map((p) => `${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(" ")}
                fill="none"
                stroke={SERIES}
                strokeWidth={2}
                strokeLinejoin="round"
                strokeLinecap="round"
              />
              {last && <circle cx={last.x} cy={last.y} r={4} fill={SERIES} stroke={SURFACE} strokeWidth={2} />}
              <text x={0} y={PLOT_H + 18} fontSize={11} fill={INK_SECONDARY} style={{ fontVariantNumeric: "tabular-nums" }}>
                {clock(points[0].sample.timestamp)}
              </text>
              {points.length > 1 && (
                <text x={PLOT_W} y={PLOT_H + 18} textAnchor="end" fontSize={11} fill={INK_SECONDARY} style={{ fontVariantNumeric: "tabular-nums" }}>
                  {clock(last.sample.timestamp)}
                </text>
              )}
            </>
          )}

          {hovered && (
            <g pointerEvents="none">
              <line x1={hovered.x} x2={hovered.x} y1={0} y2={PLOT_H} stroke={INK_SECONDARY} strokeWidth={1} opacity={0.6} />
              <circle cx={hovered.x} cy={hovered.y} r={4.5} fill={SERIES} stroke={SURFACE} strokeWidth={2} />
              <g transform={`translate(${tooltipX},${tooltipY})`}>
                <rect width={tooltipW} height={36} rx={6} fill="#0b1020" stroke={AXIS} />
                <text x={8} y={15} fontSize={12} fontWeight={700} fill="#e8eefc" style={{ fontVariantNumeric: "tabular-nums" }}>
                  {formatMbar(hovered.sample.pressureMbar)}
                </text>
                <text x={8} y={29} fontSize={10} fill={INK_SECONDARY} style={{ fontVariantNumeric: "tabular-nums" }}>
                  {clock(hovered.sample.timestamp)} · {hovered.sample.deviceId}
                </text>
              </g>
            </g>
          )}

          <rect
            width={PLOT_W}
            height={PLOT_H}
            fill="transparent"
            onPointerMove={onPointerMove}
            onPointerLeave={() => setHoverIndex(null)}
          />
        </g>
      </svg>
    </figure>
  );
}
