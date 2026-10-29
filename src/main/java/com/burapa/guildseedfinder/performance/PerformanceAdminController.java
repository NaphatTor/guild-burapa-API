package com.burapa.guildseedfinder.performance;

import com.burapa.guildseedfinder.auth.UserProfile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** ADMIN tools: rounds, scores, cumulative donations and the pass threshold. */
@RestController
@RequestMapping("/api/v1/admin/performance")
public class PerformanceAdminController {
    private final PerformanceService service;

    public PerformanceAdminController(PerformanceService service) { this.service = service; }

    @PostMapping("/rounds")
    public ResponseEntity<CompetitionRound> createRound(@RequestBody Map<String, Object> body, Authentication authentication) {
        return ResponseEntity.status(201).body(service.createRound(actor(authentication), body));
    }

    @PatchMapping("/rounds/{roundNo}")
    public CompetitionRound updateRound(@PathVariable String roundNo, @RequestBody Map<String, Object> body,
                                        Authentication authentication) {
        return service.updateRound(actor(authentication), roundNo, body);
    }

    @PutMapping("/rounds/{roundNo}/scores")
    public ResponseEntity<Void> saveScores(@PathVariable String roundNo, @RequestBody Map<String, Object> body,
                                           Authentication authentication) {
        service.saveScores(actor(authentication), roundNo, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/members/{memberId}/donations")
    public ResponseEntity<DonationRecord> addDonation(@PathVariable String memberId, @RequestBody Map<String, Object> body,
                                                      Authentication authentication) {
        return ResponseEntity.status(201).body(service.addDonation(actor(authentication), memberId, body));
    }

    @PutMapping("/settings")
    public Map<String, Integer> saveSettings(@RequestBody Map<String, Object> body, Authentication authentication) {
        return Map.of("passThreshold", service.saveThreshold(actor(authentication), body));
    }

    private static UserProfile actor(Authentication authentication) { return (UserProfile) authentication.getPrincipal(); }
}
