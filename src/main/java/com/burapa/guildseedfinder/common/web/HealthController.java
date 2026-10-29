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

    /** รับ FirestoreProbe */
    public HealthController(FirestoreProbe probe) { this.probe = probe; }

    /** GET ตอบสถานะ UP เพื่อบอกว่าแอปทำงานอยู่ */
    @GetMapping
    public Map<String, String> liveness() { return Map.of("status", "UP"); }

    /** GET ตรวจความพร้อมของ Firestore ตอบ 200 (UP) หรือ 503 (DOWN) */
    @GetMapping("/ready")
    public ResponseEntity<Map<String, String>> readiness() {
        boolean ready = probe.isReady();
        return ResponseEntity.status(ready ? 200 : 503).body(Map.of("status", ready ? "UP" : "DOWN"));
    }
}
