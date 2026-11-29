CREATE TABLE cv_milking_stage (
    stage_id UUID PRIMARY KEY,
    fazenda_id UUID NOT NULL REFERENCES fazenda(id) ON DELETE CASCADE,
    session_id VARCHAR(128) NOT NULL,
    access_id VARCHAR(128) NOT NULL,
    expected_direction VARCHAR(3) NOT NULL CHECK (expected_direction IN ('in', 'out')),
    expected_count BIGINT NOT NULL CHECK (expected_count >= 0),
    status VARCHAR(16) NOT NULL CHECK (status IN ('active', 'closed')),
    started_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at TIMESTAMP WITH TIME ZONE,
    UNIQUE (fazenda_id, session_id)
);

CREATE TABLE cv_operational_alert (
    alert_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    stage_id UUID NOT NULL REFERENCES cv_milking_stage(stage_id) ON DELETE CASCADE,
    event_id VARCHAR(128),
    alert_type VARCHAR(32) NOT NULL CHECK (alert_type IN ('wrong_direction', 'count_mismatch')),
    severity VARCHAR(16) NOT NULL CHECK (severity IN ('warning', 'info')),
    message TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
