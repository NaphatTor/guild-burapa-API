package com.burapa.guildseedfinder.common.web;

import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import com.google.api.core.ApiFuture;
import com.google.cloud.firestore.DocumentSnapshot;

@Component
public class FirestoreReadinessProbe {
    private final Firestore firestore;

    /**
     * รับ Firestore ที่ใช้ตรวจการเชื่อมต่อ
     *
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     */
    public FirestoreReadinessProbe(Firestore firestore) { this.firestore = firestore; }

    /**
     * ลองอ่านเอกสารคงที่ภายใน 5 วินาที คืน true ถ้าเชื่อมต่อได้
     *
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    public boolean isReady() {
        // Read one fixed document; it need not exist. No data is created or returned.
        ApiFuture<DocumentSnapshot> pending = firestore.document("_health/connectivity").get();
        try {
            pending.get(5, TimeUnit.SECONDS);
            return true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | TimeoutException exception) {
            pending.cancel(true);
            return false;
        }
    }
}
