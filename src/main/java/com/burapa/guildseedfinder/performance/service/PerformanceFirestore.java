package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.common.firebase.FirestoreCalls;
import com.google.api.core.ApiFuture;

/** Same failure mapping as the admin package: known API errors pass through, everything else is DATA_UNAVAILABLE. */
final class PerformanceFirestore {
    /** ซ่อน constructor เพราะเป็นคลาส utility ไม่ให้สร้าง instance */
    private PerformanceFirestore() {}

    /** รอผล Firestore ตามเวลาที่กำหนด error ของ API ส่งต่อตรงๆ ที่เหลือ/หมดเวลาเป็น DATA_UNAVAILABLE */
    static <T> T await(ApiFuture<T> operation, int seconds) { return FirestoreCalls.await(operation, seconds); }
}
