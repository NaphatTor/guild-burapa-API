package com.burapa.guildseedfinder.admin.common;

import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.google.api.core.ApiFuture;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class AdminFirestore {
    /** ป้องกันการสร้าง instance เพราะเป็น utility class */
    private AdminFirestore() {}

    /** รอผลของ ApiFuture ไม่เกิน 15 วินาที และแปลง error เป็น exception ของระบบ */
    public static <T> T await(ApiFuture<T> operation) {
        try { return operation.get(15, TimeUnit.SECONDS); }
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
