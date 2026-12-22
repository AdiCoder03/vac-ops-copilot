# SOP-VAC-002: Sputter-Ion Pump Trip & High-Current Protection

- **Document ID:** `SOP-VAC-002`
- **Scope:** Sputter-Ion Pumps (`VPI-*`) across accelerator vacuum sectors

## Conditions
- Ion pump HV supply trips when pressure exceeds `1.0e-5 mbar` or continuous discharge current exceeds protection limits.
- A tripped ion pump without a matching Penning gauge spike may indicate an HV cable fault or power-supply failure rather than a sector leak.

## Operator Triage Steps
1. Cross-check local Penning (`VGP-*`) and Pirani (`VGPB-*`) gauges in the sector.
2. If local pressure remains `< 1.0e-8 mbar`, log an equipment-expert ticket for power-supply/HV inspection; do not isolate the beamline unnecessarily.
3. If pressure is rising (`> 1.0e-7 mbar`), follow `SOP-VAC-001` immediately and confirm sector valve interlock status (`SOP-VAC-003`).
4. Remote restart of a tripped ion pump is performed only through authorized WinCC OA operator controls after verifying pressure is below the safe restart envelope (`< 1.0e-5 mbar`).
