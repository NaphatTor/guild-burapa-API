package com.burapa.guildseedfinder.flower;

import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
public class FlowerService {
    private final FlowerDao flowers;

    public FlowerService(FlowerDao flowers) { this.flowers = flowers; }

    public List<FlowerSummary> listActive() {
        return flowers.listActive().stream()
                .sorted(Comparator.comparing(FlowerSummary::name).thenComparing(FlowerSummary::flowerId))
                .toList();
    }

    public FlowerSummary create(String rawName, String uid) {
        String normalized = FlowerName.normalize(rawName);
        String name = java.text.Normalizer.normalize(rawName, java.text.Normalizer.Form.NFC)
                .strip().replaceAll("(?U)\\s+", " ");
        if (uid == null || uid.isBlank()) throw new InvalidRequestException();
        return flowers.create(name, normalized, FlowerName.id(normalized), uid);
    }

    /** ADMIN-only path (enforced by the controller): re-enable a flower an administrator previously deactivated. */
    public Optional<FlowerSummary> reactivateInactive(String rawName, String uid) {
        String normalized = FlowerName.normalize(rawName);
        String name = java.text.Normalizer.normalize(rawName, java.text.Normalizer.Form.NFC)
                .strip().replaceAll("(?U)\\s+", " ");
        if (uid == null || uid.isBlank()) throw new InvalidRequestException();
        return flowers.reactivateInactive(name, normalized, FlowerName.id(normalized));
    }
}
