# SOP-VAC-003: Sector Valve Interlock Verification & Recovery

- **Document ID:** `SOP-VAC-003`
- **Scope:** Fast/Sector Valves (`VVS-*`) and hardwired PLC vacuum interlocks

## Safety Invariant
- Sector valve closure is triggered autonomously by Tier-0 PLCs when neighboring sector pressure crosses the interlock setpoint (`>= 1.0e-6 mbar`).
- An `INTERLOCK_MISMATCH` alarm occurs if `interlockTripped = true` while the valve position readback still reports `OPEN`. This is an immediate **CRITICAL** condition requiring physical/PLC verification.

## Operator Triage Steps
1. Confirm valve limit-switch readback (`CLOSED` vs `OPEN`) directly on the WinCC OA faceplate.
2. Verify differential pressure across both sides of the sector valve before any recovery action.
3. Interlock reset and valve reopening require explicit Vacuum Expert sign-off and WinCC OA RBAC authorization. Automated analytics or LLM assistants are strictly read-only and may never issue valve commands.
