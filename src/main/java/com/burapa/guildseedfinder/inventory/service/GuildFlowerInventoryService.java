package com.burapa.guildseedfinder.inventory.service;

import com.burapa.guildseedfinder.inventory.Model.GuildFlowerInventoryRow;
import com.burapa.guildseedfinder.inventory.Model.MemberFlowerOwnership;

import com.burapa.guildseedfinder.common.cache.ApiReadCaches;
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
public class GuildFlowerInventoryService {
    private final MemberService members;
    private final FlowerService flowers;
    private final GuildFlowerInventoryFirestoreDao inventory;
    private final ApiReadCaches caches;

    /**
     * สร้าง service โดยรับ MemberService, FlowerService และ GuildFlowerInventoryFirestoreDao เข้ามาใช้
     *
     * @param members ตัวช่วย MemberService ที่เมธอดนี้เรียกใช้
     * @param flowers ตัวช่วย FlowerService ที่เมธอดนี้เรียกใช้
     * @param inventory ตัวช่วย GuildFlowerInventoryFirestoreDao ที่เมธอดนี้เรียกใช้
     */
    public GuildFlowerInventoryService(MemberService members, FlowerService flowers, GuildFlowerInventoryFirestoreDao inventory) {
        this(members, flowers, inventory, ApiReadCaches.disabled());
    }

    /**
     * ตัวที่ Spring ใช้: ผลรวมถูกจำไว้ใน ApiReadCaches และล้างเมื่อมีการบันทึกคลัง ดอกไม้ หรือสมาชิก
     *
     * @param members ตัวช่วย MemberService ที่เมธอดนี้เรียกใช้
     * @param flowers ตัวช่วย FlowerService ที่เมธอดนี้เรียกใช้
     * @param inventory ตัวช่วย GuildFlowerInventoryFirestoreDao ที่เมธอดนี้เรียกใช้
     * @param caches ตัวช่วย ApiReadCaches ที่เมธอดนี้เรียกใช้
     */
    @Autowired
    public GuildFlowerInventoryService(MemberService members, FlowerService flowers, GuildFlowerInventoryFirestoreDao inventory, ApiReadCaches caches) {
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
    public List<GuildFlowerInventoryRow> list() { return caches.get(ApiReadCaches.Key.INVENTORY, this::load); }

    /**
     * เรียก flowers.listActive แล้วส่งผลกลับให้ผู้เรียก
     *
     * @return รายการข้อมูลดอกไม้และสมาชิกที่มีดอกไม้นั้น
     */
    private List<GuildFlowerInventoryRow> load() {
        Map<String, MemberSummary> activeMembers = new HashMap<>();
        for (MemberSummary member : members.listActive()) activeMembers.put(member.memberId(), member);
        Map<String, List<MemberSummary>> owners = new HashMap<>();
        for (MemberFlowerOwnership seed : inventory.listOwnership()) {
            MemberSummary member = activeMembers.get(seed.memberId());
            if (member != null) owners.computeIfAbsent(seed.flowerId(), key -> new ArrayList<>()).add(member);
        }
        Comparator<MemberSummary> ownerOrder = Comparator.comparing(MemberSummary::gameName)
                .thenComparing(MemberSummary::memberId);
        return flowers.listActive().stream()
                .map(flower -> new GuildFlowerInventoryRow(flower.flowerId(), flower.name(),
                        owners.getOrDefault(flower.flowerId(), List.of()).stream().sorted(ownerOrder).toList()))
                .toList();
    }
}
