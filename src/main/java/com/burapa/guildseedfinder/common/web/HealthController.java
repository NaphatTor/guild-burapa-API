package com.burapa.guildseedfinder.common.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/health")
public class HealthController {
    private final FirestoreProbe probe;

    public HealthController(FirestoreProbe probe) { this.probe = probe; }

    @GetMapping
    public Map<String, String> liveness() { return Map.of("status", "UP"); }

    @GetMapping("/ready")
    public ResponseEntity<Map<String, String>> readiness() {
        boolean ready = probe.isReady();
        return ResponseEntity.status(ready ? 200 : 503).body(Map.of("status", ready ? "UP" : "DOWN"));
    }
}
