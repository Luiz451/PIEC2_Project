package com.sigg.fazendadigital;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "CV_WEBHOOK_TOKEN=integration-test",
        "CV_REPORT_TOKEN=report-test"
})
class CvEventHttpTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper json;

    private static final String FARM_A = "00000000-0000-0000-0000-000000000031";
    private static final String FARM_B = "00000000-0000-0000-0000-000000000032";

    @BeforeEach
    void resetCvTables() {
        jdbc.update("DELETE FROM cv_events");
        jdbc.update("DELETE FROM cv_camera");
        jdbc.update("DELETE FROM fazenda");
    }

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

    @Test
    void summarizesMappedFarmRespectsReplayOffsetsAndIgnoresDuplicatePassages() throws Exception {
        jdbc.update("INSERT INTO fazenda (id, nome) VALUES (?, ?)", UUID.fromString(FARM_A), "A");
        jdbc.update("INSERT INTO fazenda (id, nome) VALUES (?, ?)", UUID.fromString(FARM_B), "B");
        jdbc.update("INSERT INTO cv_camera (source_id, fazenda_id) VALUES (?, ?)", "cam-a",
                UUID.fromString(FARM_A));
        jdbc.update("INSERT INTO cv_camera (source_id, fazenda_id) VALUES (?, ?)", "cam-b",
                UUID.fromString(FARM_B));
        String entry = event("entry", "cam-a", "s", "passage", 500, "\"access_id\":\"curral\"",
                "{\"direction\":\"in\",\"confidence\":0.8,\"detector_version\":\"model\",\"track_id\":3}");
        assertThat(post(entry, "entry", "integration-test")).isEqualTo(201);
        assertThat(post(entry, "entry", "integration-test")).isEqualTo(200);
        ingest("exit", "cam-a", "s", "passage", 600, "\"access_id\":\"curral\"",
                "{\"direction\":\"out\",\"confidence\":0.8,\"detector_version\":\"model\",\"track_id\":3}");
        ingest("newer", "cam-a", "s", "occupancy", 2200, "\"area_id\":\"baia\"", "{\"count\":7}");
        ingest("older", "cam-a", "s", "occupancy", 1800, "\"area_id\":\"baia\"", "{\"count\":4}");
        ingest("different-farm", "cam-b", "s", "occupancy", 3000, "\"area_id\":\"baia\"", "{\"count\":99}");
        ingest("unmapped", "cam-c", "s", "occupancy", 3200, "\"area_id\":\"baia\"", "{\"count\":98}");
        ingest("different-session", "cam-a", "other", "occupancy", 3400, "\"area_id\":\"baia\"", "{\"count\":97}");
        ingest("old-alert", "cam-a", "s", "boundary_exit", 2500, "\"area_id\":\"baia\"", "{\"track_id\":3}");
        ingest("latest-alert", "cam-a", "s", "crowding", 8500, "\"area_id\":\"baia\"",
                "{\"count\":7,\"threshold\":6,\"duration_ms\":5000}");

        String path = "/api/v1/cv/fazendas/" + FARM_A + "/resumo";
        assertThat(get(path, "integration-test").statusCode()).isEqualTo(401);
        assertThat(get(path + "?timeBasis=replay", "report-test").statusCode()).isEqualTo(400);
        assertThat(get(path + "?alertLimit=201", "report-test").statusCode()).isEqualTo(400);
        assertThat(json.readTree(get(path, "report-test").body()).path("occupancy").size()).isZero();
        var response = get(path + "?timeBasis=replay&sessionId=s&alertLimit=1", "report-test");
        assertThat(response.statusCode()).isEqualTo(200);
        var summary = json.readTree(response.body());
        assertThat(summary.path("passages").size()).isEqualTo(1);
        var totals = summary.path("passages").get(0);
        assertThat(totals.path("accessId").asText()).isEqualTo("curral");
        assertThat(totals.path("entries").asLong()).isEqualTo(1);
        assertThat(totals.path("exits").asLong()).isEqualTo(1);
        assertThat(summary.path("occupancy").size()).isEqualTo(1);
        assertThat(summary.path("occupancy").get(0).path("count").asLong()).isEqualTo(7);
        assertThat(summary.path("alerts").size()).isEqualTo(1);
        assertThat(summary.path("alerts").get(0).path("event_id").asText()).isEqualTo("latest-alert");
    }

    @Test
    void operationalStageCoversSuccessWrongCountAndOppositeFlow() throws Exception {
        jdbc.update("INSERT INTO fazenda (id,nome) VALUES (?,?)", UUID.fromString(FARM_A), "A");
        jdbc.update("INSERT INTO cv_camera (source_id,fazenda_id) VALUES (?,?)", "cam-a", UUID.fromString(FARM_A));
        jdbc.update("INSERT INTO animal (id,fazenda_id,brinco,nome,raca,status) VALUES (?,?,?,?,?,?)", UUID.randomUUID(), UUID.fromString(FARM_A), "001", "Vaca 1", "Holandesa", "em_lactacao");
        for (String session : new String[]{"success", "wrong-count", "wrong-flow"}) {
            assertThat(stage(session, "start-entry").statusCode()).isEqualTo(201);
        }
        var entryStage=json.readTree(stage("switch-direction", "start-entry").body());
        var exitStage=json.readTree(stage("switch-direction", "start-exit").body());
        assertThat(exitStage.path("stageId").asText()).isEqualTo(entryStage.path("stageId").asText());
        assertThat(exitStage.path("expectedDirection").asText()).isEqualTo("out");
        ingest("switch-exit", "cam-a", "switch-direction", "passage", 100, "\"access_id\":\"curral\"", "{\"direction\":\"out\",\"confidence\":0.9,\"detector_version\":\"mock\",\"track_id\":4}");
        ingest("ok-entry", "cam-a", "success", "passage", 100, "\"access_id\":\"curral\"", "{\"direction\":\"in\",\"confidence\":0.9,\"detector_version\":\"mock\",\"track_id\":1}");
        ingest("opposite-exit", "cam-a", "wrong-flow", "passage", 100, "\"access_id\":\"curral\"", "{\"direction\":\"out\",\"confidence\":0.9,\"detector_version\":\"mock\",\"track_id\":2}");
        assertThat(stage("success", "close").body()).contains("\"observedCount\":1");
        assertThat(stage("wrong-count", "close").body()).contains("\"observedCount\":0");
        stage("wrong-flow", "close");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cv_operational_alert WHERE alert_type='wrong_direction'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cv_operational_alert WHERE alert_type='count_mismatch'", Integer.class)).isEqualTo(2);
        var alerts=get("/api/v1/cv/fazendas/"+FARM_A+"/etapas/wrong-flow/alertas","report-test");
        assertThat(alerts.statusCode()).isEqualTo(200);
        assertThat(json.readTree(alerts.body()).get(0).path("alertType").asText()).isEqualTo("wrong_direction");
        assertThat(stage("success","start-exit").statusCode()).isEqualTo(409);
    }

    private HttpResponse<String> stage(String session, String action) throws Exception {
        String body = "{\"session_id\":\"" + session + "\",\"access_id\":\"curral\",\"action\":\"" + action + "\"}";
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/cv/fazendas/" + FARM_A + "/etapas"))
                .header("Content-Type", "application/json").header("Authorization", "Bearer report-test")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private void ingest(String id, String camera, String session, String type, long offset,
                        String location, String data) throws Exception {
        assertThat(post(event(id, camera, session, type, offset, location, data),
                id, "integration-test")).isEqualTo(201);
    }

    private static String event(String id, String camera, String session, String type, long offset,
                                String location, String data) {
        return """
                {"schema_version":2,"event_id":"%s","event_type":"%s",
                "source_id":"%s","session_id":"%s","occurred_at":"2026-11-22T12:00:00Z",
                "time_basis":"replay","video_offset_ms":%d,%s,"data":%s}
                """.formatted(id, type, camera, session, offset, location, data);
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Authorization", "Bearer " + token).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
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
