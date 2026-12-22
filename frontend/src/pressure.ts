export type PressureBand = "nominal" | "warn" | "critical";

export function classifyPressure(pressureMbar: number): PressureBand {
  if (pressureMbar >= 1e-6) return "critical";
  if (pressureMbar >= 1e-8) return "warn";
  return "nominal";
}

export function formatMbar(pressureMbar: number): string {
  return `${pressureMbar.toExponential(2)} mbar`;
}
