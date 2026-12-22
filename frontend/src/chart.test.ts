import { describe, expect, it } from "vitest";
import { buildChartPoints, buildPolylinePoints, pressureToY, sortAlarmsBySeverity } from "./chart";
import type { AlarmEvent, TelemetrySample } from "./types";

function sample(overrides: Partial<TelemetrySample>): TelemetrySample {
  return {
    deviceId: "VGP-34A",
    sector: "SEC-34",
    deviceKind: "PENNING_GAUGE",
    pressureMbar: 1e-10,
    valveState: "NA",
    interlockTripped: false,
    timestamp: "2026-12-22T10:00:00Z",
    ...overrides
  };
}

function alarm(overrides: Partial<AlarmEvent>): AlarmEvent {
  return {
    id: 1,
    deviceId: "VGP-34A",
    sector: "SEC-34",
    severity: "WARN",
    ruleCode: "WARN_UHV_PRESSURE",
    message: "",
    acknowledged: false,
    createdAt: "2026-12-22T10:00:00Z",
    ...overrides
  };
}

describe("pressureToY", () => {
  it("maps the log bounds onto the box edges", () => {
    expect(pressureToY(1e-4, 200)).toBeCloseTo(0);
    expect(pressureToY(1e-11, 200)).toBeCloseTo(200);
  });

  it("is linear in log10(pressure)", () => {
    // 1e-8 is 4 of 7 decades below the top; 1e-6 is 2 of 7.
    expect(pressureToY(1e-8, 700)).toBeCloseTo(400);
    expect(pressureToY(1e-6, 700)).toBeCloseTo(200);
  });

  it("clamps out-of-range and invalid readings", () => {
    expect(pressureToY(1, 200)).toBe(0);
    expect(pressureToY(1e-15, 200)).toBe(200);
    expect(pressureToY(0, 200)).toBe(200);
    expect(pressureToY(-1e-6, 200)).toBe(200);
    expect(pressureToY(Number.NaN, 200)).toBe(200);
  });

  it("is monotonic: higher pressure is nearer the top", () => {
    const ys = [1e-10, 1e-9, 1e-8, 1e-7, 1e-6, 1e-5].map((p) => pressureToY(p, 200));
    for (let i = 1; i < ys.length; i++) expect(ys[i]).toBeLessThan(ys[i - 1]);
  });

  it("honours custom exponent bounds", () => {
    expect(pressureToY(1e-6, 100, -8, -4)).toBeCloseTo(50);
  });
});

describe("buildPolylinePoints", () => {
  it("returns an empty string when there are no readings", () => {
    expect(buildPolylinePoints([], 600, 200)).toBe("");
  });

  it("orders points chronologically regardless of input order", () => {
    const points = buildPolylinePoints(
      [
        sample({ timestamp: "2026-12-22T10:00:20Z", pressureMbar: 1e-4 }),
        sample({ timestamp: "2026-12-22T10:00:00Z", pressureMbar: 1e-11 }),
        sample({ timestamp: "2026-12-22T10:00:10Z", pressureMbar: 1e-8 })
      ],
      600,
      700
    );
    expect(points).toBe("0.0,700.0 300.0,400.0 600.0,0.0");
  });

  it("ignores devices that are not Penning gauges", () => {
    const points = buildChartPoints(
      [
        sample({ timestamp: "2026-12-22T10:00:00Z" }),
        sample({ deviceKind: "ION_PUMP", deviceId: "VPI-34A", timestamp: "2026-12-22T10:00:05Z" }),
        sample({ deviceKind: "SECTOR_VALVE", deviceId: "VVS-34", timestamp: "2026-12-22T10:00:07Z" }),
        sample({ timestamp: "2026-12-22T10:00:10Z" })
      ],
      600,
      200
    );
    expect(points.map((p) => p.sample.deviceKind)).toEqual(["PENNING_GAUGE", "PENNING_GAUGE"]);
  });

  it("centres a single reading", () => {
    expect(buildPolylinePoints([sample({ pressureMbar: 1e-4 })], 600, 200)).toBe("300.0,0.0");
  });

  it("drops samples with unparseable timestamps", () => {
    expect(buildChartPoints([sample({ timestamp: "not-a-date" })], 600, 200)).toEqual([]);
  });
});

describe("sortAlarmsBySeverity", () => {
  it("orders INTERLOCK > CRITICAL > WARN > INFO", () => {
    const sorted = sortAlarmsBySeverity([
      alarm({ id: 1, severity: "INFO" }),
      alarm({ id: 2, severity: "WARN" }),
      alarm({ id: 3, severity: "INTERLOCK" }),
      alarm({ id: 4, severity: "CRITICAL" })
    ]);
    expect(sorted.map((a) => a.severity)).toEqual(["INTERLOCK", "CRITICAL", "WARN", "INFO"]);
  });

  it("puts the newest alarm first within a severity", () => {
    const sorted = sortAlarmsBySeverity([
      alarm({ id: 1, createdAt: "2026-12-22T10:00:00Z" }),
      alarm({ id: 2, createdAt: "2026-12-22T10:05:00Z" }),
      alarm({ id: 3, severity: "CRITICAL", createdAt: "2026-12-22T09:00:00Z" })
    ]);
    expect(sorted.map((a) => a.id)).toEqual([3, 2, 1]);
  });

  it("does not mutate its input", () => {
    const input = [alarm({ id: 1, severity: "INFO" }), alarm({ id: 2, severity: "INTERLOCK" })];
    sortAlarmsBySeverity(input);
    expect(input.map((a) => a.id)).toEqual([1, 2]);
  });
});
