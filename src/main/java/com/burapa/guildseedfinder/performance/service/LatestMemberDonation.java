package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.DonationRecord;

/** Picks which cumulative total is "latest". Totals are snapshots, so the newer date wins and nothing is summed. */
final class LatestMemberDonation {
    /** ซ่อน constructor เพราะเป็นคลาส utility ไม่ให้สร้าง instance */
    private LatestMemberDonation() {}

    /**
     * Returns the record that should be shown as latest after {@code incoming} is stored.
     *
     * @param current ข้อมูลยอดบริจาคที่บันทึก ที่ส่งเข้าเมธอด
     * @param incoming ข้อมูลยอดบริจาคที่บันทึก ที่ส่งเข้าเมธอด
     * @return ข้อมูลยอดบริจาคที่บันทึก
     */
    static DonationRecord choose(DonationRecord current, DonationRecord incoming) {
        if (current == null) return incoming;
        // ISO yyyy-MM-dd sorts correctly as text. A same-day correction replaces the earlier value.
        return incoming.recordedOn().compareTo(current.recordedOn()) >= 0 ? incoming : current;
    }
}
