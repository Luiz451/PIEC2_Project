CREATE TABLE cv_camera (
    source_id VARCHAR(128) PRIMARY KEY,
    fazenda_id UUID NOT NULL REFERENCES fazenda (id)
);

CREATE INDEX idx_cv_camera_fazenda ON cv_camera (fazenda_id);

ALTER TABLE cv_events
    ADD COLUMN source_id VARCHAR(128);
ALTER TABLE cv_events
    ADD COLUMN session_id VARCHAR(128);
ALTER TABLE cv_events
    ADD COLUMN event_type VARCHAR(32);
ALTER TABLE cv_events
    ADD COLUMN time_basis VARCHAR(8);
ALTER TABLE cv_events
    ADD COLUMN occurred_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE cv_events
    ADD COLUMN video_offset_ms BIGINT;
ALTER TABLE cv_events
    ADD COLUMN access_id VARCHAR(128);
ALTER TABLE cv_events
    ADD COLUMN area_id VARCHAR(128);
ALTER TABLE cv_events
    ADD COLUMN direction VARCHAR(3);
ALTER TABLE cv_events
    ADD COLUMN cattle_count BIGINT;

CREATE INDEX idx_cv_events_source_scope ON cv_events (source_id, time_basis, session_id, event_type);

-- Cria a projeção dos eventos v2 aceitos desde a migração V4.
UPDATE cv_events AS event
SET source_id = previous.body->>'source_id',
    session_id = previous.body->>'session_id',
    event_type = previous.body->>'event_type',
    time_basis = previous.body->>'time_basis',
    occurred_at = (previous.body->>'occurred_at')::timestamptz,
    video_offset_ms = (previous.body->>'video_offset_ms')::bigint,
    access_id = previous.body->>'access_id',
    area_id = previous.body->>'area_id',
    direction = previous.body->'data'->>'direction',
    cattle_count = (previous.body->'data'->>'count')::bigint
FROM (SELECT event_id, payload::jsonb AS body FROM cv_events) AS previous
WHERE previous.event_id = event.event_id;
