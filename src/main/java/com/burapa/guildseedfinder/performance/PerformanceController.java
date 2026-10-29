package com.burapa.guildseedfinder.performance;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Read-only results for any signed-in MEMBER or ADMIN. */
@RestController
@RequestMapping("/api/v1/performance")
public class PerformanceController {
    private final PerformanceService service;

    public PerformanceController(PerformanceService service) { this.service = service; }

    @GetMapping
    public PerformanceOverview overview(@RequestParam(name = "recentRounds", required = false) Integer recentRounds) {
        return service.overview(recentRounds);
    }

    @GetMapping("/rounds")
    public RoundsInfo rounds() { return service.roundsInfo(); }

    @GetMapping("/members/{memberId}/scores")
    public List<RoundScore> memberScores(@PathVariable String memberId) { return service.memberScores(memberId); }

    @GetMapping("/members/{memberId}/donations")
    public DonationHistory donations(@PathVariable String memberId) { return service.donationHistory(memberId); }
}
