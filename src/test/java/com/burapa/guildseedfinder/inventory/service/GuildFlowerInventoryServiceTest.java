package com.burapa.guildseedfinder.inventory.service;

import com.burapa.guildseedfinder.inventory.Model.GuildFlowerInventoryRow;
import com.burapa.guildseedfinder.inventory.Model.MemberFlowerOwnership;

import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.flower.service.FlowerService;
import com.burapa.guildseedfinder.flower.Model.FlowerSummary;
import com.burapa.guildseedfinder.member.service.MemberService;
import com.burapa.guildseedfinder.member.Model.MemberSummary;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.burapa.guildseedfinder.common.cache.ApiReadCaches;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

class GuildFlowerInventoryServiceTest {
    /** ทดสอบกรณี includesUnownedFlowersAndFiltersInactiveOwners */
    @Test
    void includesUnownedFlowersAndFiltersInactiveOwners() {
        GuildFlowerInventoryService service = new GuildFlowerInventoryService(members(), flowers(), new GuildFlowerInventoryFirestoreDao(null) {
            /**
             * อ่านรายการค่าในส่วน Ownership
             *
             * @return รายการค่าชนิด MemberFlowerOwnership
             */
            @Override public List<MemberFlowerOwnership> listOwnership() {
                return List.of(new MemberFlowerOwnership("member-1", "flower-1"),
                        new MemberFlowerOwnership("inactive-member", "flower-2"));
            }
        });
        List<GuildFlowerInventoryRow> result = service.list();
        assertEquals(2, result.size());
        assertEquals("member-1", result.getFirst().owners().getFirst().memberId());
        assertTrue(result.get(1).owners().isEmpty());
    }

    /** ทดสอบกรณี failedSeedReadDoesNotBecomeEmptyOverview */
    @Test
    void failedSeedReadDoesNotBecomeEmptyOverview() {
        GuildFlowerInventoryService service = new GuildFlowerInventoryService(members(), flowers(), new GuildFlowerInventoryFirestoreDao(null) {
            /**
             * อ่านรายการค่าในส่วน Ownership
             *
             * @return รายการค่าชนิด MemberFlowerOwnership
             */
            @Override public List<MemberFlowerOwnership> listOwnership() {
                throw new DataUnavailableException();
            }
        });
        assertThrows(DataUnavailableException.class, service::list);
    }

    /** ทดสอบกรณี cachedOverviewIsReloadedOnlyAfterASave */
    @Test
    void cachedOverviewIsReloadedOnlyAfterASave() {
        AtomicInteger loads = new AtomicInteger();
        ApiReadCaches caches = new ApiReadCaches(Duration.ofMinutes(5));
        GuildFlowerInventoryService service = new GuildFlowerInventoryService(members(), flowers(), new GuildFlowerInventoryFirestoreDao(null) {
            /**
             * อ่านรายการค่าในส่วน Ownership
             *
             * @return รายการค่าชนิด MemberFlowerOwnership
             */
            @Override public List<MemberFlowerOwnership> listOwnership() {
                loads.incrementAndGet();
                return List.of(new MemberFlowerOwnership("member-1", "flower-1"));
            }
        }, caches);
        service.list();
        service.list();
        assertEquals(1, loads.get());
        caches.seedsChanged();
        service.list();
        assertEquals(2, loads.get());
    }

    /**
     * เรียก List.of แล้วส่งผลกลับให้ผู้เรียก
     *
     * @return ค่าชนิด MemberService
     */
    private static MemberService members() {
        return new MemberService(null) {
            /**
             * อ่านรายการค่าในส่วน Active
             *
             * @return รายการข้อมูลสรุปของสมาชิก
             */
            @Override public List<MemberSummary> listActive() {
                return List.of(new MemberSummary("member-1", "Member", null, true, 0));
            }
        };
    }

    /**
     * เรียก List.of แล้วส่งผลกลับให้ผู้เรียก
     *
     * @return ค่าชนิด FlowerService
     */
    private static FlowerService flowers() {
        return new FlowerService(null) {
            /**
             * อ่านรายการค่าในส่วน Active
             *
             * @return รายการข้อมูลสรุปดอกไม้
             */
            @Override public List<FlowerSummary> listActive() {
                return List.of(new FlowerSummary("flower-1", "A", "a", true),
                        new FlowerSummary("flower-2", "B", "b", true));
            }
        };
    }
}
