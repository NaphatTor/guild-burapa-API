package com.burapa.guildseedfinder.flower;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ResponseEntity;

import java.security.Principal;

import java.util.List;

@RestController
@RequestMapping("/api/v1/flowers")
public class FlowerController {
    private final FlowerService flowers;

    public FlowerController(FlowerService flowers) { this.flowers = flowers; }

    @GetMapping
    public List<FlowerSummary> list() { return flowers.listActive(); }

    @PostMapping
    public ResponseEntity<FlowerSummary> create(@RequestBody CreateFlowerRequest request, Principal principal) {
        return ResponseEntity.status(201).body(flowers.create(request.name(), principal.getName()));
    }
}
