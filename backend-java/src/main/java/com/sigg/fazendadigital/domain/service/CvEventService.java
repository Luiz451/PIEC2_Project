package com.sigg.fazendadigital.domain.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;

@Service
public class CvEventService {

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public CvEventService(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public HttpStatus store(String eventId, JsonNode event) {
        try {
            JsonNode data = event.path("data");
            jdbc.update("""
                    INSERT INTO cv_events (event_id, payload, source_id, session_id, event_type,
                        time_basis, occurred_at, video_offset_ms, access_id, area_id, direction, cattle_count)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, eventId, json.writeValueAsString(event),
                    event.path("source_id").asText(), event.path("session_id").asText(),
                    event.path("event_type").asText(), event.path("time_basis").asText(),
                    OffsetDateTime.parse(event.path("occurred_at").asText()),
                    event.has("video_offset_ms") ? event.path("video_offset_ms").asLong() : null,
                    event.has("access_id") ? event.path("access_id").asText() : null,
                    event.has("area_id") ? event.path("area_id").asText() : null,
                    data.has("direction") ? data.path("direction").asText() : null,
                    data.has("count") ? data.path("count").asLong() : null);
            return HttpStatus.CREATED;
        } catch (DuplicateKeyException duplicate) {
            String original = jdbc.queryForObject(
                    "SELECT payload FROM cv_events WHERE event_id = ?", String.class, eventId);
            return event.equals(json.readTree(original)) ? HttpStatus.OK : HttpStatus.CONFLICT;
        }
    }
}
