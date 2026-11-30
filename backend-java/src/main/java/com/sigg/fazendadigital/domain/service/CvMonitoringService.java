package com.sigg.fazendadigital.domain.service;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class CvMonitoringService {

    private static final String SCOPE = """
            FROM cv_events e
            JOIN cv_camera c ON c.source_id = e.source_id
            WHERE c.fazenda_id = :fazendaId AND e.time_basis = :basis
            """;
    private static final String LATEST = """
            ORDER BY e.video_offset_ms DESC NULLS LAST, e.occurred_at DESC,
                     e.received_at DESC, e.event_id DESC
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper json;

    public CvMonitoringService(NamedParameterJdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Summary summarize(UUID fazendaId, String basis, String sessionId, int alertLimit) {
        var params = new MapSqlParameterSource()
                .addValue("fazendaId", fazendaId).addValue("basis", basis)
                .addValue("sessionId", sessionId).addValue("alertLimit", alertLimit);
        if (Boolean.FALSE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM fazenda WHERE id = :fazendaId)", params, Boolean.class))) {
            return null;
        }

        String scope = sessionId == null ? SCOPE : SCOPE + " AND e.session_id = :sessionId\n";
        List<AccessTotals> passages = jdbc.query("""
                SELECT e.access_id, SUM(CASE WHEN e.direction = 'in' THEN 1 ELSE 0 END) AS entries,
                       SUM(CASE WHEN e.direction = 'out' THEN 1 ELSE 0 END) AS exits
                """ + scope + """
                    AND e.event_type = 'passage'
                GROUP BY e.access_id
                ORDER BY e.access_id
                """, params, (row, i) -> new AccessTotals(
                row.getString("access_id"), row.getLong("entries"), row.getLong("exits")));

        List<Occupancy> occupancy = jdbc.query("""
                SELECT source_id, area_id, cattle_count, occurred_at, video_offset_ms, session_id
                FROM (
                    SELECT e.*, ROW_NUMBER() OVER (PARTITION BY e.source_id, e.area_id
                """ + LATEST + ") AS position_in_region\n" + scope + """
                    AND e.event_type = 'occupancy'
                ) latest WHERE position_in_region = 1 ORDER BY source_id, area_id
                """, params, (row, i) -> new Occupancy(
                row.getString("source_id"), row.getString("area_id"), row.getLong("cattle_count"),
                row.getObject("occurred_at", OffsetDateTime.class), row.getObject("video_offset_ms", Long.class),
                row.getString("session_id")));

        List<JsonNode> alerts = jdbc.query("SELECT e.payload\n" + scope + """
                  AND e.event_type IN ('crowding', 'immobility', 'boundary_exit', 'outside_area')
                """ + LATEST + " LIMIT :alertLimit",
                params, (row, i) -> json.readTree(row.getString("payload")));

        return new Summary(fazendaId, basis, sessionId, passages, occupancy, alerts);
    }

    public record Summary(UUID fazendaId, String timeBasis, String sessionId, List<AccessTotals> passages,
                          List<Occupancy> occupancy, List<JsonNode> alerts) {}

    public record AccessTotals(String accessId, long entries, long exits) {}

    public record Occupancy(String sourceId, String areaId, long count, OffsetDateTime occurredAt,
                            Long videoOffsetMs, String sessionId) {}
}
