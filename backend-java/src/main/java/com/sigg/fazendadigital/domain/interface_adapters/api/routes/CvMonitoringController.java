package com.sigg.fazendadigital.domain.interface_adapters.api.routes;

import com.sigg.fazendadigital.domain.service.CvMonitoringService;
import com.sigg.fazendadigital.domain.service.CvMonitoringService.Summary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

@RestController
public class CvMonitoringController {

    private final CvMonitoringService monitoring;
    private final byte[] authorization;

    public CvMonitoringController(CvMonitoringService monitoring, @Value("${CV_REPORT_TOKEN:}") String token) {
        this.monitoring = monitoring;
        this.authorization = token.isBlank() ? null : ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping("/api/v1/cv/fazendas/{fazendaId}/resumo")
    public ResponseEntity<Summary> summarize(
            @PathVariable("fazendaId") UUID fazendaId,
            @RequestHeader(value = "Authorization", required = false) String supplied,
            @RequestParam(name = "timeBasis", defaultValue = "live") String timeBasis,
            @RequestParam(name = "sessionId", required = false) String sessionId,
            @RequestParam(name = "alertLimit", defaultValue = "50") int alertLimit) {
        if (authorization == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        if (supplied == null || !MessageDigest.isEqual(authorization, supplied.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if ((!timeBasis.equals("live") && !timeBasis.equals("replay"))
                || (timeBasis.equals("replay") && sessionId == null)
                || (sessionId != null && (sessionId.isBlank() || sessionId.length() > 128))
                || alertLimit < 1 || alertLimit > 200) {
            return ResponseEntity.badRequest().build();
        }
        Summary result = monitoring.summarize(fazendaId, timeBasis, sessionId, alertLimit);
        return result == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(result);
    }
}
