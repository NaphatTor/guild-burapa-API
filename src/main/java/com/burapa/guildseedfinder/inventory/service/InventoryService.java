package com.burapa.guildseedfinder.inventory.service;

import com.burapa.guildseedfinder.inventory.Model.InventoryRow;
import com.burapa.guildseedfinder.inventory.Model.SeedOwnership;

import com.burapa.guildseedfinder.common.cache.ReadCaches;
import com.burapa.guildseedfinder.flower.service.FlowerService;
import com.burapa.guildseedfinder.member.service.MemberService;
import com.burapa.guildseedfinder.member.Model.MemberSummary;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final ReadCaches caches;

    /**
     * สร้าง service โดยรับ MemberService, FlowerService และ InventoryDao เข้ามาใช้
     *
     * @param members ตัวช่วย MemberService ที่เมธอดนี้เรียกใช้
     * @param flowers ตัวช่วย FlowerService ที่เมธอดนี้เรียกใช้
     * @param inventory ตัวช่วย InventoryDao ที่เมธอดนี้เรียกใช้
     */
    public InventoryService(MemberService members, FlowerService flowers, InventoryDao inventory) {
        this(members, flowers, inventory, ReadCaches.disabled());
    }

    /**
     * ตัวที่ Spring ใช้: ผลรวมถูกจำไว้ใน ReadCaches และล้างเมื่อมีการบันทึกคลัง ดอกไม้ หรือสมาชิก
     *
     * @param members ตัวช่วย MemberService ที่เมธอดนี้เรียกใช้
     * @param flowers ตัวช่วย FlowerService ที่เมธอดนี้เรียกใช้
     * @param inventory ตัวช่วย InventoryDao ที่เมธอดนี้เรียกใช้
     * @param caches ตัวช่วย ReadCaches ที่เมธอดนี้เรียกใช้
     */
    @Autowired
    public InventoryService(MemberService members, FlowerService flowers, InventoryDao inventory, ReadCaches caches) {
        this.members = members;
        this.flowers = flowers;
        this.inventory = inventory;
        this.caches = caches;
    }

    /**
     * รวมดอกไม้ที่ active กับเจ้าของเมล็ด โดยเรียงเจ้าของตาม gameName แล้ว memberId
     *
     * @return รายการข้อมูลดอกไม้และสมาชิกที่มีดอกไม้นั้น
     */
    public List<InventoryRow> list() { return caches.get(ReadCaches.Key.INVENTORY, this::load); }

    /**
     * เรียก flowers.listActive แล้วส่งผลกลับให้ผู้เรียก
     *
     * @return รายการข้อมูลดอกไม้และสมาชิกที่มีดอกไม้นั้น
     */
    private List<InventoryRow> load() {
        Map<String, MemberSummary> activeMembers = new HashMap<>();
        for (MemberSummary member : members.listActive()) activeMembers.put(member.memberId(), member);
        Map<String, List<MemberSummary>> owners = new HashMap<>();
        for (SeedOwnership seed : inventory.listOwnership()) {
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
