package com.sigg.fazendadigital.domain.interface_adapters.api.routes;

import com.sigg.fazendadigital.domain.service.CvStageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

@RestController
public class CvStageController {
    private final CvStageService stages;
    private final byte[] token;
    public CvStageController(CvStageService stages, @Value("${CV_REPORT_TOKEN:}") String token) {
        this.stages=stages; this.token=token.isBlank()?null:("Bearer "+token).getBytes(StandardCharsets.UTF_8);
    }
    @PostMapping("/api/v1/cv/fazendas/{farmId}/etapas")
    public ResponseEntity<?> action(@PathVariable UUID farmId, @RequestHeader(value="Authorization",required=false) String supplied, @RequestBody Map<String,String> body) {
        if(token==null) return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        if(supplied==null||!MessageDigest.isEqual(token,supplied.getBytes(StandardCharsets.UTF_8))) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        String session=body.get("session_id"), access=body.get("access_id"), action=body.get("action");
        if(session==null||session.isBlank()||session.length()>128||action==null) return ResponseEntity.badRequest().build();
        try {
            if("start-entry".equals(action)||"start-exit".equals(action)) {
                if(access==null||access.isBlank()||access.length()>128) return ResponseEntity.badRequest().build();
                return ResponseEntity.status(HttpStatus.CREATED).body(stages.start(farmId,session,access,"start-entry".equals(action)?"in":"out"));
            }
            if("close".equals(action)) return ResponseEntity.ok(stages.close(farmId,session));
            return ResponseEntity.badRequest().build();
        } catch(IllegalStateException e) { return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error",e.getMessage())); }
        catch(IllegalArgumentException e) { return ResponseEntity.badRequest().body(Map.of("error",e.getMessage())); }
    }

    @GetMapping("/api/v1/cv/fazendas/{farmId}/etapas/{sessionId}/alertas")
    public ResponseEntity<?> alerts(@PathVariable UUID farmId,@PathVariable String sessionId,@RequestHeader(value="Authorization",required=false) String supplied) {
        if(token==null) return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        if(supplied==null||!MessageDigest.isEqual(token,supplied.getBytes(StandardCharsets.UTF_8))) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return ResponseEntity.ok(stages.alerts(farmId,sessionId));
    }
}
