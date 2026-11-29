package com.sigg.fazendadigital.domain.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class CvStageService {
    private final JdbcTemplate jdbc;

    public CvStageService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional
    public StageResult start(UUID farmId, String sessionId, String accessId, String direction) {
        if (!"in".equals(direction) && !"out".equals(direction)) throw new IllegalArgumentException("direction must be in or out");
        long expected = jdbc.queryForObject("SELECT count(*) FROM animal WHERE fazenda_id=? AND status NOT IN ('vendido','morto')", Long.class, farmId);
        var active = jdbc.query("SELECT stage_id,status FROM cv_milking_stage WHERE fazenda_id=? AND session_id=? FOR UPDATE",
                (r,n) -> new Object[]{r.getObject("stage_id", UUID.class),r.getString("status")}, farmId, sessionId);
        if (!active.isEmpty()) {
            UUID existingId=(UUID)active.get(0)[0];
            if (!"active".equals(active.get(0)[1])) throw new IllegalStateException("stage already closed");
            jdbc.update("UPDATE cv_milking_stage SET access_id=?,expected_direction=?,expected_count=? WHERE stage_id=?", accessId,direction,expected,existingId);
            return new StageResult(existingId,sessionId,direction,expected,0,"active");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO cv_milking_stage(stage_id,fazenda_id,session_id,access_id,expected_direction,expected_count,status) VALUES(?,?,?,?,?,?,'active')", id, farmId, sessionId, accessId, direction, expected);
        return new StageResult(id, sessionId, direction, expected, 0, "active");
    }

    @Transactional(readOnly = true)
    public java.util.List<OperationalAlert> alerts(UUID farmId, String sessionId) {
        return jdbc.query("SELECT a.alert_id,a.event_id,a.alert_type,a.severity,a.message,a.created_at FROM cv_operational_alert a JOIN cv_milking_stage s ON s.stage_id=a.stage_id WHERE s.fazenda_id=? AND s.session_id=? ORDER BY a.created_at,a.alert_id",
                (r,n) -> new OperationalAlert(r.getObject("alert_id",UUID.class),r.getString("event_id"),r.getString("alert_type"),r.getString("severity"),r.getString("message"),r.getObject("created_at",java.time.OffsetDateTime.class)),farmId,sessionId);
    }

    @Transactional
    public StageResult close(UUID farmId, String sessionId) {
        var rows = jdbc.query("SELECT stage_id,access_id,expected_direction,expected_count,status FROM cv_milking_stage WHERE fazenda_id=? AND session_id=? FOR UPDATE", (r,n) -> new Object[]{r.getObject("stage_id", UUID.class),r.getString("access_id"),r.getString("expected_direction"),r.getLong("expected_count"),r.getString("status")}, farmId, sessionId);
        if (rows.isEmpty()) throw new IllegalArgumentException("stage not found");
        Object[] row=rows.get(0); UUID id=(UUID)row[0]; String access=(String)row[1], direction=(String)row[2]; long expected=(long)row[3];
        if (!"active".equals(row[4])) throw new IllegalArgumentException("stage already closed");
        Long observed=jdbc.queryForObject("SELECT count(DISTINCT e.event_id) FROM cv_events e JOIN cv_camera c ON c.source_id=e.source_id WHERE c.fazenda_id=? AND e.session_id=? AND e.access_id=? AND e.event_type='passage' AND e.direction=?", Long.class, farmId, sessionId, access, direction);
        jdbc.update("UPDATE cv_milking_stage SET status='closed',ended_at=CURRENT_TIMESTAMP WHERE stage_id=?", id);
        if (observed != expected) jdbc.update("INSERT INTO cv_operational_alert(alert_id,stage_id,alert_type,severity,message) VALUES(?,?,'count_mismatch','info',?)", UUID.randomUUID(), id, "Contagem observada: " + observed + "; cadastro ativo: " + expected + ". Recomenda-se uma contagem de verificação.");
        return new StageResult(id, sessionId, direction, expected, observed, "closed");
    }

    public record StageResult(UUID stageId, String sessionId, String expectedDirection, long expectedCount, long observedCount, String status) {}
    public record OperationalAlert(UUID alertId,String eventId,String alertType,String severity,String message,java.time.OffsetDateTime createdAt) {}
}
