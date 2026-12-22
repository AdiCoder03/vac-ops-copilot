#!/usr/bin/env python3
"""Simulated accelerator vacuum SCADA/PLC telemetry generator.

Models four UHV sectors (SEC-12, SEC-34, SEC-56, SEC-78) with Penning gauges,
Pirani gauges, sputter-ion pumps, and sector valves. Supports deterministic
scenario replay (for tests/demos) and continuous Kafka streaming.
"""
from __future__ import annotations

import dataclasses
import datetime as dt
import json
import math
import os
import random
import sys
import time
from typing import Iterable, List, Optional


@dataclasses.dataclass(frozen=True)
class TelemetryReading:
    device_id: str
    sector: str
    device_kind: str  # PENNING_GAUGE | PIRANI_GAUGE | ION_PUMP | SECTOR_VALVE
    pressure_mbar: float
    valve_state: str  # OPEN | CLOSED | NA
    interlock_tripped: bool
    timestamp: str

    def to_json(self) -> str:
        return json.dumps({
            "deviceId": self.device_id,
            "sector": self.sector,
            "deviceKind": self.device_kind,
            "pressureMbar": self.pressure_mbar,
            "valveState": self.valve_state,
            "interlockTripped": self.interlock_tripped,
            "timestamp": self.timestamp,
        })


SECTORS = ("SEC-12", "SEC-34", "SEC-56", "SEC-78")
INTERLOCK_SETPOINT_MBAR = 1.0e-6


class VacuumSectorSimulator:
    """Deterministic-seedable physics-inspired UHV sector telemetry simulator."""

    def __init__(self, seed: int = 42, start_time: Optional[dt.datetime] = None) -> None:
        self._rng = random.Random(seed)
        self._now = start_time or dt.datetime.now(dt.timezone.utc)
        self._step = 0
        # Baseline UHV pressures in mbar (~2e-10 to 8e-10 mbar)
        self._sector_pressure = {
            "SEC-12": 3.2e-10,
            "SEC-34": 4.8e-10,
            "SEC-56": 2.5e-10,
            "SEC-78": 6.1e-10,
        }
        self._leak_sector: Optional[str] = None
        self._leak_ticks_remaining = 0

    def inject_leak(self, sector: str, duration_ticks: int = 12) -> None:
        if sector not in self._sector_pressure:
            raise ValueError(f"unknown sector: {sector}")
        self._leak_sector = sector
        self._leak_ticks_remaining = max(1, duration_ticks)

    def tick(self, step_seconds: float = 2.0) -> List[TelemetryReading]:
        self._step += 1
        self._now = self._now + dt.timedelta(seconds=step_seconds)
        ts = self._now.isoformat().replace("+00:00", "Z")

        # Periodically trigger a realistic transient leak in SEC-34 during live demo runs
        if self._leak_ticks_remaining == 0 and self._step % 25 == 10:
            self.inject_leak("SEC-34", duration_ticks=10)

        readings: List[TelemetryReading] = []
        for sector in SECTORS:
            p = self._sector_pressure[sector]
            if self._leak_sector == sector and self._leak_ticks_remaining > 0:
                # Exponential pressure rise simulating a beamline leak transient
                p = min(5.0e-5, p * 3.8 + 4.0e-8)
            else:
                # Logarithmic pumping recovery back toward nominal UHV
                nominal = 3.5e-10
                p = max(nominal, p * 0.65)
                jitter = math.exp(self._rng.uniform(-0.08, 0.08))
                p = max(1.0e-11, p * jitter)

            self._sector_pressure[sector] = p
            interlock = p >= INTERLOCK_SETPOINT_MBAR
            valve_state = "CLOSED" if interlock else "OPEN"
            num = sector.split("-")[1]

            readings.append(TelemetryReading(
                device_id=f"VGP-{num}A",
                sector=sector,
                device_kind="PENNING_GAUGE",
                pressure_mbar=float(f"{p:.3e}"),
                valve_state="NA",
                interlock_tripped=interlock,
                timestamp=ts,
            ))
            readings.append(TelemetryReading(
                device_id=f"VPI-{num}1",
                sector=sector,
                device_kind="ION_PUMP",
                pressure_mbar=float(f"{p * 1.05:.3e}"),
                valve_state="NA",
                interlock_tripped=interlock,
                timestamp=ts,
            ))
            readings.append(TelemetryReading(
                device_id=f"VVS-{num}",
                sector=sector,
                device_kind="SECTOR_VALVE",
                pressure_mbar=float(f"{p:.3e}"),
                valve_state=valve_state,
                interlock_tripped=interlock,
                timestamp=ts,
            ))

        if self._leak_ticks_remaining > 0:
            self._leak_ticks_remaining -= 1
            if self._leak_ticks_remaining == 0:
                self._leak_sector = None

        return readings


def stream_to_kafka(bootstrap: str, topic: str, interval_sec: float) -> None:
    from kafka import KafkaProducer  # type: ignore

    producer = KafkaProducer(
        bootstrap_servers=[bootstrap],
        value_serializer=lambda s: s.encode("utf-8"),
        key_serializer=lambda k: k.encode("utf-8"),
    )
    sim = VacuumSectorSimulator()
    print(f"Streaming simulated vacuum telemetry to {bootstrap} topic={topic}", flush=True)
    while True:
        for reading in sim.tick(step_seconds=interval_sec):
            producer.send(topic, key=reading.sector, value=reading.to_json())
        producer.flush()
        time.sleep(interval_sec)


def main(argv: Optional[Iterable[str]] = None) -> int:
    bootstrap = os.environ.get("KAFKA_BOOTSTRAP", "").strip()
    topic = os.environ.get("KAFKA_TOPIC", "vacuum.telemetry")
    interval = float(os.environ.get("SIM_INTERVAL_SEC", "2.0"))
    if bootstrap:
        stream_to_kafka(bootstrap, topic, interval)
        return 0
    sim = VacuumSectorSimulator(seed=42)
    for reading in sim.tick():
        print(reading.to_json())
    return 0


if __name__ == "__main__":
    sys.exit(main())
