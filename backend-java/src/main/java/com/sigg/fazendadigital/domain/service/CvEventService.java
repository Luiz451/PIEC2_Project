package com.sigg.fazendadigital.domain.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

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
            jdbc.update("INSERT INTO cv_events (event_id, payload) VALUES (?, ?)",
                    eventId, json.writeValueAsString(event));
            return HttpStatus.CREATED;
        } catch (DuplicateKeyException duplicate) {
            String original = jdbc.queryForObject(
                    "SELECT payload FROM cv_events WHERE event_id = ?", String.class, eventId);
            return event.equals(json.readTree(original)) ? HttpStatus.OK : HttpStatus.CONFLICT;
        }
    }
}
