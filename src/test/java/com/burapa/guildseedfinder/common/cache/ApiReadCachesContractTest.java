package com.burapa.guildseedfinder.common.cache;

import com.burapa.guildseedfinder.flower.controller.FlowerController;
import com.burapa.guildseedfinder.flower.Model.FlowerSummary;
import com.burapa.guildseedfinder.flower.service.FlowerDao;
import com.burapa.guildseedfinder.flower.service.FlowerService;
import java.time.Duration;
import java.util.List;
import static org.mockito.Mockito.*;
import com.burapa.guildseedfinder.inventory.controller.GuildFlowerInventoryController;
import com.burapa.guildseedfinder.member.controller.MemberController;
import com.burapa.guildseedfinder.performance.controller.GuildLeaguePerformanceController;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.security.Principal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import java.lang.reflect.Method;

/**
 * ApiReadCaches เก็บผลชุดเดียวให้ทุกผู้ใช้ ถ้าวันหนึ่ง endpoint เหล่านี้เริ่มรับผู้ใช้หรือ parameter เข้ามากรองข้อมูล
 * ผลที่จำไว้ของคนหนึ่งจะไปโผล่ให้อีกคนเห็น เทสต์นี้จึงตรึงว่า inventory/member list() ต้องไม่รับอะไรเลย
 * Flower list accepts includeInactive; its active/all results must occupy separate cache entries.
 * ถ้าจำเป็นต้องเปลี่ยน ให้แยก cache ตามผู้ใช้หรือเลิกใช้ ApiReadCaches กับ endpoint นั้นก่อน
 */
class ApiReadCachesContractTest {
    /** ทดสอบกรณี cachedListEndpointsTakeNoUserOrFilter */
    @Test
    void cachedListEndpointsTakeNoUserOrFilter() throws Exception {
        for (Class<?> controller : new Class<?>[] { GuildFlowerInventoryController.class, MemberController.class })
            assertEquals(0, controller.getMethod("list").getParameterCount(), controller.getSimpleName() + ".list()");
    }

    /** ทดสอบกรณี flowerListTakesOnlyTheCachePartitionFilter */
    @Test
    void flowerListTakesOnlyTheCachePartitionFilter() throws Exception {
        assertEquals(1, FlowerController.class.getMethod("list", boolean.class).getParameterCount());
    }

    /** ทดสอบกรณี activeAndAllFlowerListsUseSeparateCacheEntries */
    @Test
    void activeAndAllFlowerListsUseSeparateCacheEntries() {
        var dao = mock(FlowerDao.class);
        var active = new FlowerSummary("active", "Active", "active", true);
        var inactive = new FlowerSummary("inactive", "Inactive", "inactive", false);
        when(dao.listActive()).thenReturn(List.of(active));
        when(dao.listAll()).thenReturn(List.of(active, inactive));
        var controller = new FlowerController(new FlowerService(
                dao, new ApiReadCaches(Duration.ofMinutes(5))));
        assertEquals(List.of(active, inactive), controller.list(true));
        assertEquals(List.of(active), controller.list(false));
        assertEquals(List.of(active, inactive), controller.list(true));
        assertEquals(List.of(active), controller.list(false));
        verify(dao).listActive();
        verify(dao).listAll();
    }

    /** GuildLeaguePerformanceController ใช้ cache แยกตาม parameter (จำนวนรอบ, memberId) ซึ่งต้องไม่ใช่ตัวตนของผู้เรียก */
    @Test
    void cachedPerformanceEndpointsTakeNoCaller() {
        for (Method method : GuildLeaguePerformanceController.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(method.getModifiers())) continue;
            for (Class<?> type : method.getParameterTypes())
                assertFalse(Principal.class.isAssignableFrom(type)
                        || type.getName().startsWith("org.springframework.security"), method.getName());
        }
    }
}
