package com.burapa.guildseedfinder.common.firebase;

import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.google.api.core.ApiFuture;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** จุดเดียวที่รอผล Firestore: error ของ API ที่รู้จักส่งต่อตรง ๆ ที่เหลือและหมดเวลาเป็น DATA_UNAVAILABLE */
public final class FirestoreOperationSupport {
    /** utility class ไม่ให้สร้าง instance */
    private FirestoreOperationSupport() {}

    /**
     * รอผลของ ApiFuture ไม่เกินจำนวนวินาทีที่กำหนด
     *
     * @param operation ค่า operation ชนิด {@code ApiFuture<T>} ที่เมธอดรับมา
     * @param seconds ค่า seconds ชนิด long ที่เมธอดรับมา
     * @return ค่าชนิด T
     */
    public static <T> T await(ApiFuture<T> operation, long seconds) {
        try {
            return operation.get(seconds, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException exception) {
            throw mapped(exception);
        } catch (TimeoutException exception) {
            operation.cancel(true);
            throw new DataUnavailableException();
        }
    }

    /**
     * แปลงความล้มเหลวของ future เป็น exception ของระบบ โดยไล่ดู cause ทั้งสายหา error ที่รู้จักก่อน
     *
     * @param failure ค่า failure ชนิด ExecutionException ที่เมธอดรับมา
     * @return ค่าชนิด RuntimeException
     */
    public static RuntimeException mapped(ExecutionException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConflictException conflict) return conflict;
            if (cause instanceof InvalidRequestException invalid) return invalid;
            if (cause instanceof ResourceNotFoundException missing) return missing;
            if (cause instanceof DataUnavailableException unavailable) return unavailable;
        }
        return new DataUnavailableException();
    }
}
