import { describe, expect, it } from "vitest";
import { classifyPressure, formatMbar } from "./pressure";

describe("pressure classification and formatting", () => {
  it("classifies nominal, warning, and critical UHV pressures per SOP-VAC-001", () => {
    expect(classifyPressure(3.2e-10)).toBe("nominal");
    expect(classifyPressure(2.5e-8)).toBe("warn");
    expect(classifyPressure(1.5e-6)).toBe("critical");
  });

  it("formats scientific notation in mbar", () => {
    expect(formatMbar(3.5e-6)).toBe("3.50e-6 mbar");
  });
});
