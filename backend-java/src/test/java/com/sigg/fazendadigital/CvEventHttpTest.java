package com.sigg.fazendadigital;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "CV_WEBHOOK_TOKEN=integration-test"
})
class CvEventHttpTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void storesOnceAndReportsRetryAndConflictingPayload() throws Exception {
        String occupancy = """
                {"schema_version":2,"event_id":"vision-1","event_type":"occupancy",
                "source_id":"cam","session_id":"s","occurred_at":"2026-11-22T12:00:00Z",
                "time_basis":"replay","video_offset_ms":200,"area_id":"baia","data":{"count":4}}
                """;

        assertThat(post(occupancy, "vision-1", null)).isEqualTo(401);
        assertThat(post(occupancy, "different", "integration-test")).isEqualTo(400);
        assertThat(post(occupancy.replace("\"schema_version\":2", "\"schema_version\":1"),
                "vision-1", "integration-test")).isEqualTo(400);
        assertThat(post(occupancy.replace("\"video_offset_ms\":200,", ""),
                "vision-1", "integration-test")).isEqualTo(400);
        assertThat(post(occupancy, "vision-1", "integration-test")).isEqualTo(201);
        assertThat(post(occupancy, "vision-1", "integration-test")).isEqualTo(200);
        assertThat(post(occupancy.replace("\"count\":4", "\"count\":5"),
                "vision-1", "integration-test")).isEqualTo(409);

        String crowding = occupancy.replace("vision-1", "vision-2").replace("occupancy", "crowding")
                .replace("\"count\":4", "\"count\":4,\"threshold\":4,\"duration_ms\":5000");
        assertThat(post(crowding, "vision-2", "integration-test")).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cv_events", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT payload FROM cv_events WHERE event_id='vision-1'",
                String.class)).contains("\"count\":4");
    }

    private int post(String body, String key, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/cv/events"))
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", key);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return client.send(request.POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
