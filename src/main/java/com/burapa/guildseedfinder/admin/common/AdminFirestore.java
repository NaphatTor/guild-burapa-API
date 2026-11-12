package com.burapa.guildseedfinder.admin.common;

import com.burapa.guildseedfinder.common.firebase.FirestoreCalls;
import com.google.api.core.ApiFuture;

public final class AdminFirestore {
    /** ป้องกันการสร้าง instance เพราะเป็น utility class */
    private AdminFirestore() {}

    /** รอผลของ ApiFuture ไม่เกิน 15 วินาที และแปลง error เป็น exception ของระบบ */
    public static <T> T await(ApiFuture<T> operation) { return FirestoreCalls.await(operation, 15); }
}
