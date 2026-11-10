package com.burapa.guildseedfinder.common.web;

import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class FirestoreProbe {
    private final Firestore firestore;

    /** รับ Firestore ที่ใช้ตรวจการเชื่อมต่อ */
    public FirestoreProbe(Firestore firestore) { this.firestore = firestore; }

    /** ลองอ่านเอกสารคงที่ภายใน 5 วินาที คืน true ถ้าเชื่อมต่อได้ */
    public boolean isReady() {
        // Read one fixed document; it need not exist. No data is created or returned.
        com.google.api.core.ApiFuture<com.google.cloud.firestore.DocumentSnapshot> pending = firestore.document("_health/connectivity").get();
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
