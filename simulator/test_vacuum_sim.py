import datetime as dt
import json
import unittest

from simulator.vacuum_sim import INTERLOCK_SETPOINT_MBAR, SECTORS, VacuumSectorSimulator


class VacuumSectorSimulatorTest(unittest.TestCase):
    def test_nominal_tick_emits_all_sectors_and_valid_json(self) -> None:
        sim = VacuumSectorSimulator(seed=7, start_time=dt.datetime(2026, 12, 22, 10, 0, 0, tzinfo=dt.timezone.utc))
        readings = sim.tick()
        self.assertEqual(len(readings), len(SECTORS) * 3)
        for r in readings:
            payload = json.loads(r.to_json())
            self.assertIn(payload["sector"], SECTORS)
            self.assertLess(payload["pressureMbar"], 1.0e-8)
            self.assertFalse(payload["interlockTripped"])
            if payload["deviceKind"] == "SECTOR_VALVE":
                self.assertEqual(payload["valveState"], "OPEN")

    def test_injected_leak_crosses_interlock_and_closes_sector_valve(self) -> None:
        sim = VacuumSectorSimulator(seed=7, start_time=dt.datetime(2026, 12, 22, 10, 0, 0, tzinfo=dt.timezone.utc))
        sim.inject_leak("SEC-34", duration_ticks=8)
        tripped = False
        for _ in range(8):
            for r in sim.tick():
                if r.sector == "SEC-34" and r.device_kind == "SECTOR_VALVE" and r.pressure_mbar >= INTERLOCK_SETPOINT_MBAR:
                    self.assertTrue(r.interlock_tripped)
                    self.assertEqual(r.valve_state, "CLOSED")
                    tripped = True
        self.assertTrue(tripped, "expected injected leak to trip SEC-34 interlock and close VVS-34")

    def test_unknown_sector_leak_raises(self) -> None:
        sim = VacuumSectorSimulator(seed=7)
        with self.assertRaises(ValueError):
            sim.inject_leak("SEC-99")


if __name__ == "__main__":
    unittest.main()
