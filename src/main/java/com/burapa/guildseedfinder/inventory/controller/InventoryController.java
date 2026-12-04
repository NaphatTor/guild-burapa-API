package com.burapa.guildseedfinder.inventory.controller;

import com.burapa.guildseedfinder.inventory.Model.InventoryRow;
import com.burapa.guildseedfinder.inventory.service.InventoryService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory")
public class InventoryController {
    private final InventoryService inventory;

    /**
     * สร้าง controller โดยรับ InventoryService เข้ามาใช้
     *
     * @param inventory ตัวช่วย InventoryService ที่เมธอดนี้เรียกใช้
     */
    public InventoryController(InventoryService inventory) { this.inventory = inventory; }

    /**
     * ดึงตารางคลังเมล็ดพันธุ์ ว่าดอกไม้แต่ละชนิดมีสมาชิกคนไหนเป็นเจ้าของ
     *
     * @return รายการข้อมูลดอกไม้และสมาชิกที่มีดอกไม้นั้น
     */
    @GetMapping
    public List<InventoryRow> list() { return inventory.list(); }
}
