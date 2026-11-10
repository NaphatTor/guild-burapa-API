package com.burapa.guildseedfinder.inventory.service;

import com.burapa.guildseedfinder.inventory.Model.InventoryRow;
import com.burapa.guildseedfinder.inventory.Model.SeedOwnership;

import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.flower.service.FlowerService;
import com.burapa.guildseedfinder.flower.Model.FlowerSummary;
import com.burapa.guildseedfinder.member.service.MemberService;
import com.burapa.guildseedfinder.member.Model.MemberSummary;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InventoryServiceTest {
    @Test
    void includesUnownedFlowersAndFiltersInactiveOwners() {
        com.burapa.guildseedfinder.inventory.service.InventoryService service = new InventoryService(members(), flowers(), new InventoryDao(null) {
            @Override public List<SeedOwnership> listOwnership() {
                return List.of(new SeedOwnership("member-1", "flower-1"),
                        new SeedOwnership("inactive-member", "flower-2"));
            }
        });
        List<com.burapa.guildseedfinder.inventory.Model.InventoryRow> result = service.list();
        assertEquals(2, result.size());
        assertEquals("member-1", result.getFirst().owners().getFirst().memberId());
        assertTrue(result.get(1).owners().isEmpty());
    }

    @Test
    void failedSeedReadDoesNotBecomeEmptyOverview() {
        com.burapa.guildseedfinder.inventory.service.InventoryService service = new InventoryService(members(), flowers(), new InventoryDao(null) {
            @Override public List<SeedOwnership> listOwnership() {
                throw new DataUnavailableException();
            }
        });
        assertThrows(DataUnavailableException.class, service::list);
    }

    @Test
    void cachedOverviewIsReloadedOnlyAfterASave() {
        java.util.concurrent.atomic.AtomicInteger loads = new java.util.concurrent.atomic.AtomicInteger();
        com.burapa.guildseedfinder.common.cache.ReadCaches caches = new com.burapa.guildseedfinder.common.cache.ReadCaches(java.time.Duration.ofMinutes(5));
        com.burapa.guildseedfinder.inventory.service.InventoryService service = new InventoryService(members(), flowers(), new InventoryDao(null) {
            @Override public List<SeedOwnership> listOwnership() {
                loads.incrementAndGet();
                return List.of(new SeedOwnership("member-1", "flower-1"));
            }
        }, caches);
        service.list();
        service.list();
        assertEquals(1, loads.get());
        caches.seedsChanged();
        service.list();
        assertEquals(2, loads.get());
    }

    private static MemberService members() {
        return new MemberService(null) {
            @Override public List<MemberSummary> listActive() {
                return List.of(new MemberSummary("member-1", "Member", null, true, 0));
            }
        };
    }

    private static FlowerService flowers() {
        return new FlowerService(null) {
            @Override public List<FlowerSummary> listActive() {
                return List.of(new FlowerSummary("flower-1", "A", "a", true),
                        new FlowerSummary("flower-2", "B", "b", true));
            }
        };
    }
}
