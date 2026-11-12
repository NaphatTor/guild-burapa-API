package com.burapa.guildseedfinder.common.cache;

import com.burapa.guildseedfinder.flower.controller.FlowerController;
import com.burapa.guildseedfinder.inventory.controller.InventoryController;
import com.burapa.guildseedfinder.member.controller.MemberController;
import com.burapa.guildseedfinder.performance.controller.PerformanceController;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.security.Principal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import java.lang.reflect.Method;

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

    /** PerformanceController ใช้ cache แยกตาม parameter (จำนวนรอบ, memberId) ซึ่งต้องไม่ใช่ตัวตนของผู้เรียก */
    @Test
    void cachedPerformanceEndpointsTakeNoCaller() {
        for (Method method : PerformanceController.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(method.getModifiers())) continue;
            for (Class<?> type : method.getParameterTypes())
                assertFalse(Principal.class.isAssignableFrom(type)
                        || type.getName().startsWith("org.springframework.security"), method.getName());
        }
    }
}
