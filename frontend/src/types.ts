export interface TelemetrySample {
  deviceId: string;
  sector: string;
  deviceKind: "PENNING_GAUGE" | "PIRANI_GAUGE" | "ION_PUMP" | "SECTOR_VALVE";
  pressureMbar: number;
  valveState: "OPEN" | "CLOSED" | "NA";
  interlockTripped: boolean;
  timestamp: string;
}

export interface AlarmEvent {
  id: number;
  deviceId: string;
  sector: string;
  severity: "INFO" | "WARN" | "CRITICAL" | "INTERLOCK";
  ruleCode: string;
  message: string;
  acknowledged: boolean;
  createdAt: string;
}

export interface CopilotResponse {
  answer: string;
  safetyVerdict: "VERIFIED_READ_ONLY" | "GROUNDING_WARNING" | "REFUSED_SAFETY_BOUNDARY";
  citedSops: string[];
  liveReadingsUsed: TelemetrySample[];
  verificationWarnings: string[];
  refusalReason: string | null;
}
