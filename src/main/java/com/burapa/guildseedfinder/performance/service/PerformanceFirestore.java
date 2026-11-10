package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.google.api.core.ApiFuture;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Same failure mapping as the admin package: known API errors pass through, everything else is DATA_UNAVAILABLE. */
final class PerformanceFirestore {
    /** ซ่อน constructor เพราะเป็นคลาส utility ไม่ให้สร้าง instance */
    private PerformanceFirestore() {}

    /** รอผล Firestore ตามเวลาที่กำหนด error ของ API ส่งต่อตรงๆ ที่เหลือ/หมดเวลาเป็น DATA_UNAVAILABLE */
    static <T> T await(ApiFuture<T> operation, int seconds) {
        try { return operation.get(seconds, TimeUnit.SECONDS); }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException exception) {
            for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof ConflictException conflict) throw conflict;
                if (cause instanceof InvalidRequestException invalid) throw invalid;
                if (cause instanceof ResourceNotFoundException missing) throw missing;
            }
            throw new DataUnavailableException();
        } catch (TimeoutException exception) {
            throw new DataUnavailableException();
        }
    }
}
