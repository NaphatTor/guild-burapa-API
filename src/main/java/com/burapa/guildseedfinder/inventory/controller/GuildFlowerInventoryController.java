package com.burapa.guildseedfinder.inventory.controller;

import com.burapa.guildseedfinder.inventory.Model.GuildFlowerInventoryRow;
import com.burapa.guildseedfinder.inventory.service.GuildFlowerInventoryService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory")
public class GuildFlowerInventoryController {
    private final GuildFlowerInventoryService inventory;

    /**
     * สร้าง controller โดยรับ GuildFlowerInventoryService เข้ามาใช้
     *
     * @param inventory ตัวช่วย GuildFlowerInventoryService ที่เมธอดนี้เรียกใช้
     */
    public GuildFlowerInventoryController(GuildFlowerInventoryService inventory) { this.inventory = inventory; }

    /**
     * ดึงตารางคลังเมล็ดพันธุ์ ว่าดอกไม้แต่ละชนิดมีสมาชิกคนไหนเป็นเจ้าของ
     *
     * @return รายการข้อมูลดอกไม้และสมาชิกที่มีดอกไม้นั้น
     */
    @GetMapping
    public List<GuildFlowerInventoryRow> list() { return inventory.list(); }
}
