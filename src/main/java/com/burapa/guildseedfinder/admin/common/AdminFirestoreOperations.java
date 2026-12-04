package com.burapa.guildseedfinder.admin.common;

import com.burapa.guildseedfinder.common.firebase.FirestoreOperationSupport;
import com.google.api.core.ApiFuture;

public final class AdminFirestoreOperations {
    /** ป้องกันการสร้าง instance เพราะเป็น utility class */
    private AdminFirestoreOperations() {}

    /**
     * รอผลของ ApiFuture ไม่เกิน 15 วินาที และแปลง error เป็น exception ของระบบ
     *
     * @param operation ค่า operation ชนิด {@code ApiFuture<T>} ที่เมธอดรับมา
     * @return ค่าชนิด T
     */
    public static <T> T await(ApiFuture<T> operation) { return FirestoreOperationSupport.await(operation, 15); }
}
