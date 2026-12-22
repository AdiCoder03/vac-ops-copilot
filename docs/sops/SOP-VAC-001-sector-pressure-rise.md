# SOP-VAC-001: Sector Pressure Rise & Leak Triage

- **Document ID:** `SOP-VAC-001`
- **Scope:** Ultra-High Vacuum (UHV) beamline sectors (`SEC-12`, `SEC-34`, `SEC-56`, `SEC-78`)
- **Primary Instrumentation:** Penning cold-cathode gauges (`VGP*`), Pirani gauges (`VGPB*`), Sector Valves (`VVS*`)

## Thresholds (mbar)
- **Nominal UHV:** `< 1.0e-9 mbar`
- **Warning (`WARN_UHV_PRESSURE`):** `> 1.0e-8 mbar`
- **Critical (`CRIT_UHV_PRESSURE`):** `> 1.0e-6 mbar`
- **Rapid Leak Rate (`RAPID_PRESSURE_RISE`):** `dP/dt > 5.0e-8 mbar/s` sustained across consecutive readings

## Operator Triage Steps
1. Compare adjacent Penning gauges in the affected sector to distinguish a true vacuum leak from single-gauge contamination or discharge.
2. Check whether the sector valve (`VVS-*`) has already been closed automatically by the PLC vacuum interlock (`interlockTripped = true`).
3. Verify sputter-ion pump currents (`VPI-*`) in the same sector: correlated current spikes confirm real gas load rather than gauge readout drift.
4. Notify the Vacuum Equipment Expert on call before attempting any valve state transition. **Never bypass a PLC vacuum interlock.**
