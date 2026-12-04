package com.burapa.guildseedfinder.flower.controller;

import com.burapa.guildseedfinder.flower.Model.CreateFlowerRequest;
import com.burapa.guildseedfinder.flower.Model.FlowerSummary;
import com.burapa.guildseedfinder.flower.service.FlowerService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import com.burapa.guildseedfinder.common.error.ConflictException;

import java.security.Principal;

import java.util.List;

@RestController
@RequestMapping("/api/v1/flowers")
public class FlowerController {
    private final FlowerService flowers;

    /**
     * สร้าง controller โดยรับ FlowerService เข้ามาใช้
     *
     * @param flowers ตัวช่วย FlowerService ที่เมธอดนี้เรียกใช้
     */
    public FlowerController(FlowerService flowers) { this.flowers = flowers; }

    /**
     * ดึงรายการดอกไม้ที่ active ทั้งหมด หรือรวมที่ปิดใช้งานด้วยเมื่อส่ง includeInactive=true
     *
     * @param includeInactive ส่ง true เพื่อรวมดอกไม้ที่ปิดใช้งานด้วย ค่าเริ่มต้นเป็น false
     * @return รายการข้อมูลสรุปดอกไม้
     */
    @GetMapping
    public List<FlowerSummary> list(@RequestParam(name = "includeInactive", defaultValue = "false") boolean includeInactive) {
        return includeInactive ? flowers.listAll() : flowers.listActive();
    }

    /**
     * สร้างดอกไม้ใหม่ ถ้าชื่อซ้ำและเป็น ADMIN จะเปิดใช้ดอกไม้ที่ถูกปิดไว้อีกครั้ง
     *
     * @param request ข้อมูลชื่อดอกไม้ (name) ที่ส่งมา
     * @param principal ตัวแทนบัญชีผู้ใช้ที่ผ่านการยืนยันตัวตน
     * @return HTTP 201 พร้อมข้อมูลดอกไม้ที่สร้าง หรือ HTTP 200 เมื่อแอดมินเปิดใช้งานดอกไม้เดิม
     */
    @PostMapping
    public ResponseEntity<FlowerSummary> create(@RequestBody CreateFlowerRequest request, Principal principal) {
        try {
            return ResponseEntity.status(201).body(flowers.create(request.name(), principal.getName()));
        } catch (ConflictException conflict) {
            // A deactivated flower keeps its id. Only an ADMIN may re-enable it; a MEMBER must not undo an administrator's
            // curation, so members keep the 409. Missing or already-active flowers also stay 409.
            if (!isAdmin(principal)) throw conflict;
            return flowers.reactivateInactive(request.name(), principal.getName())
                    .map(flower -> ResponseEntity.ok(flower)).orElseThrow(() -> conflict);
        }
    }

    /**
     * เช็คว่าผู้ใช้มี role ADMIN หรือไม่
     *
     * @param principal ตัวแทนบัญชีผู้ใช้ที่ผ่านการยืนยันตัวตน
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    private static boolean isAdmin(Principal principal) {
        return principal instanceof Authentication authentication
                && authentication.getAuthorities().stream().anyMatch(grant -> "ROLE_ADMIN".equals(grant.getAuthority()));
    }
}
