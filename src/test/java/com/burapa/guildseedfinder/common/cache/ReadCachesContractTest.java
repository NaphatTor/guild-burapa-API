package com.burapa.guildseedfinder.common.cache;

import com.burapa.guildseedfinder.flower.FlowerController;
import com.burapa.guildseedfinder.inventory.InventoryController;
import com.burapa.guildseedfinder.member.MemberController;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * ReadCaches เก็บผลชุดเดียวให้ทุกผู้ใช้ ถ้าวันหนึ่ง endpoint เหล่านี้เริ่มรับผู้ใช้หรือ parameter เข้ามากรองข้อมูล
 * ผลที่จำไว้ของคนหนึ่งจะไปโผล่ให้อีกคนเห็น เทสต์นี้จึงตรึงไว้ว่า list() ต้องไม่รับอะไรเลย
 * ถ้าจำเป็นต้องเปลี่ยน ให้แยก cache ตามผู้ใช้หรือเลิกใช้ ReadCaches กับ endpoint นั้นก่อน
 */
class ReadCachesContractTest {
    @Test
    void cachedListEndpointsTakeNoUserOrFilter() throws Exception {
        for (Class<?> controller : new Class<?>[] { InventoryController.class, MemberController.class, FlowerController.class })
            assertEquals(0, controller.getMethod("list").getParameterCount(), controller.getSimpleName() + ".list()");
    }
}
