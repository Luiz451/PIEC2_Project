package com.sigg.fazendadigital.domain.interface_adapters.api.routes;

import com.sigg.fazendadigital.domain.service.CvEventService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

@RestController
public class CvEventController {

    private final CvEventService events;
    private final ObjectMapper json;
    private final byte[] authorization;

    public CvEventController(CvEventService events, ObjectMapper json,
                             @Value("${CV_WEBHOOK_TOKEN:}") String token) {
        this.events = events;
        this.json = json;
        this.authorization = token.isBlank() ? null : ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping(path = "/api/v1/cv/events", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> receive(
            @RequestHeader(value = "Authorization", required = false) String supplied,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody String body) {
        if (authorization == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        if (supplied == null || !MessageDigest.isEqual(authorization, supplied.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (body.length() > 16_384) {
            return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).build();
        }

        JsonNode event;
        try {
            event = json.readTree(body);
        } catch (JacksonException malformed) {
            return ResponseEntity.badRequest().build();
        }
        if (!valid(event, idempotencyKey)) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.status(events.store(idempotencyKey, event)).build();
    }

    private static boolean valid(JsonNode event, String id) {
        if (event == null || !event.isObject() || !text(event.path("event_id"))
                || !event.path("event_id").asText().equals(id)
                || !event.path("schema_version").isIntegralNumber()
                || !event.path("schema_version").canConvertToInt()
                || event.path("schema_version").asInt() != 2
                || !text(event.path("source_id")) || !text(event.path("session_id"))) {
            return false;
        }
        try {
            OffsetDateTime.parse(event.path("occurred_at").asText());
        } catch (DateTimeParseException invalidTimestamp) {
            return false;
        }
        switch (event.path("time_basis").asText()) {
            case "replay" -> {
                if (!counter(event.path("video_offset_ms"))) {
                    return false;
                }
            }
            case "live" -> {
                if (event.has("video_offset_ms")) {
                    return false;
                }
            }
            default -> {
                return false;
            }
        }

        String kind = event.path("event_type").asText();
        JsonNode data = event.path("data");
        if (!data.isObject()) {
            return false;
        }
        if ("passage".equals(kind)) {
            return text(event.path("access_id")) && !event.has("area_id") && data.size() == 4
                    && ("in".equals(data.path("direction").asText()) || "out".equals(data.path("direction").asText()))
                    && data.path("confidence").isNumber()
                    && data.path("confidence").asDouble() >= 0 && data.path("confidence").asDouble() <= 1
                    && text(data.path("detector_version")) && counter(data.path("track_id"));
        }
        if (!text(event.path("area_id")) || event.has("access_id")) {
            return false;
        }
        return switch (kind) {
            case "occupancy" -> data.size() == 1 && counter(data.path("count"));
            case "crowding" -> data.size() == 3 && counter(data.path("count"))
                    && counter(data.path("threshold")) && counter(data.path("duration_ms"));
            case "immobility" -> data.size() == 2 && counter(data.path("track_id"))
                    && counter(data.path("duration_ms"));
            case "boundary_exit", "outside_area" -> data.size() == 1 && counter(data.path("track_id"));
            default -> false;
        };
    }

    private static boolean text(JsonNode value) {
        return value.isTextual() && !value.asText().isBlank() && value.asText().length() <= 128;
    }

    private static boolean counter(JsonNode value) {
        return value.isIntegralNumber() && value.canConvertToLong() && value.asLong() >= 0;
    }
}
