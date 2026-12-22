import type { AlarmEvent, TelemetrySample } from "./types";

/** Pure chart math — no DOM access, so it runs under plain Node in tests. */

export const CHART_MIN_EXP = -11;
export const CHART_MAX_EXP = -4;

/**
 * Maps a pressure onto an SVG Y coordinate on a log10 scale.
 * 10^maxExp sits at y = 0 (top), 10^minExp at y = height (bottom).
 * Out-of-range values clamp; non-positive or non-finite readings pin to the bottom.
 */
export function pressureToY(
  pressureMbar: number,
  height: number,
  minExp = CHART_MIN_EXP,
  maxExp = CHART_MAX_EXP
): number {
  if (!Number.isFinite(pressureMbar) || pressureMbar <= 0) return height;
  const exp = Math.min(maxExp, Math.max(minExp, Math.log10(pressureMbar)));
  return ((maxExp - exp) / (maxExp - minExp)) * height;
}

export interface ChartPoint {
  x: number;
  y: number;
  sample: TelemetrySample;
}

/**
 * Penning gauge readings in chronological order, positioned in a width x height box.
 * X is proportional to time; a single reading (or identical timestamps) is centred.
 * Samples with unparseable timestamps are dropped.
 */
export function buildChartPoints(samples: TelemetrySample[], width: number, height: number): ChartPoint[] {
  const readings = samples
    .filter((s) => s.deviceKind === "PENNING_GAUGE")
    .map((sample) => ({ sample, t: Date.parse(sample.timestamp) }))
    .filter((r) => Number.isFinite(r.t))
    .sort((a, b) => a.t - b.t);
  if (readings.length === 0) return [];

  const t0 = readings[0].t;
  const span = readings[readings.length - 1].t - t0;
  return readings.map(({ sample, t }) => ({
    x: span > 0 ? ((t - t0) / span) * width : width / 2,
    y: pressureToY(sample.pressureMbar, height),
    sample
  }));
}

/** SVG `points` attribute ("x,y x,y …") for the Penning gauge trend, oldest first. */
export function buildPolylinePoints(samples: TelemetrySample[], width: number, height: number): string {
  return buildChartPoints(samples, width, height)
    .map((p) => `${p.x.toFixed(1)},${p.y.toFixed(1)}`)
    .join(" ");
}

const SEVERITY_RANK: Record<AlarmEvent["severity"], number> = {
  INTERLOCK: 0,
  CRITICAL: 1,
  WARN: 2,
  INFO: 3
};

/** INTERLOCK > CRITICAL > WARN > INFO, then newest first. Returns a new array. */
export function sortAlarmsBySeverity(alarms: AlarmEvent[]): AlarmEvent[] {
  return [...alarms].sort((a, b) => {
    const bySeverity = SEVERITY_RANK[a.severity] - SEVERITY_RANK[b.severity];
    if (bySeverity !== 0) return bySeverity;
    return Date.parse(b.createdAt) - Date.parse(a.createdAt);
  });
}
