package com.burapa.guildseedfinder.inventory;

import com.burapa.guildseedfinder.flower.FlowerService;
import com.burapa.guildseedfinder.member.MemberService;
import com.burapa.guildseedfinder.member.MemberSummary;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class InventoryService {
    private final MemberService members;
    private final FlowerService flowers;
    private final InventoryDao inventory;

    public InventoryService(MemberService members, FlowerService flowers, InventoryDao inventory) {
        this.members = members;
        this.flowers = flowers;
        this.inventory = inventory;
    }

    public List<InventoryRow> list() {
        Map<String, MemberSummary> activeMembers = new HashMap<>();
        for (MemberSummary member : members.listActive()) activeMembers.put(member.memberId(), member);
        Map<String, List<MemberSummary>> owners = new HashMap<>();
        for (SeedOwnership seed : inventory.listSeeds(List.copyOf(activeMembers.keySet()))) {
            MemberSummary member = activeMembers.get(seed.memberId());
            if (member != null) owners.computeIfAbsent(seed.flowerId(), key -> new ArrayList<>()).add(member);
        }
        Comparator<MemberSummary> ownerOrder = Comparator.comparing(MemberSummary::gameName)
                .thenComparing(MemberSummary::memberId);
        return flowers.listActive().stream()
                .map(flower -> new InventoryRow(flower.flowerId(), flower.name(),
                        owners.getOrDefault(flower.flowerId(), List.of()).stream().sorted(ownerOrder).toList()))
                .toList();
    }
}
