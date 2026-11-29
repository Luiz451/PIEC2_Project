CREATE TABLE cv_milking_stage (
    stage_id UUID PRIMARY KEY,
    fazenda_id UUID NOT NULL REFERENCES fazenda(id) ON DELETE CASCADE,
    session_id VARCHAR(128) NOT NULL,
    access_id VARCHAR(128) NOT NULL,
    expected_direction VARCHAR(3) NOT NULL,
    expected_count BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at TIMESTAMP WITH TIME ZONE,
    UNIQUE (fazenda_id, session_id)
);
CREATE TABLE cv_operational_alert (
    alert_id UUID PRIMARY KEY,
    stage_id UUID NOT NULL REFERENCES cv_milking_stage(stage_id) ON DELETE CASCADE,
    event_id VARCHAR(128),
    alert_type VARCHAR(32) NOT NULL,
    severity VARCHAR(16) NOT NULL,
    message TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
