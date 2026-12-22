CREATE EXTENSION IF NOT EXISTS timescaledb;

CREATE TABLE IF NOT EXISTS telemetry_samples (
    id                BIGSERIAL,
    device_id         VARCHAR(64) NOT NULL,
    sector            VARCHAR(32) NOT NULL,
    device_kind       VARCHAR(32) NOT NULL,
    pressure_mbar     DOUBLE PRECISION NOT NULL,
    valve_state       VARCHAR(16) NOT NULL,
    interlock_tripped BOOLEAN NOT NULL DEFAULT FALSE,
    recorded_at       TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (id, recorded_at)
);

SELECT create_hypertable('telemetry_samples', 'recorded_at', if_not_exists => TRUE);

CREATE INDEX IF NOT EXISTS idx_telemetry_sector_time
    ON telemetry_samples (sector, recorded_at DESC);

CREATE TABLE IF NOT EXISTS alarm_events (
    id           BIGSERIAL PRIMARY KEY,
    device_id    VARCHAR(64) NOT NULL,
    sector       VARCHAR(32) NOT NULL,
    severity     VARCHAR(16) NOT NULL,
    rule_code    VARCHAR(64) NOT NULL,
    message      TEXT NOT NULL,
    acknowledged BOOLEAN NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_alarms_open_time
    ON alarm_events (acknowledged, created_at DESC);
