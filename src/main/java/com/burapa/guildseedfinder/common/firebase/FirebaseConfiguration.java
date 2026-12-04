package com.burapa.guildseedfinder.common.firebase;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.cloud.FirestoreClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.util.Date;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(FirebaseProperties.class)
public class FirebaseConfiguration {
    /**
     * สร้าง FirebaseApp ตามโหมด emulator หรือโหมดจริง (ADC) หลังตรวจ environment
     *
     * @param properties ค่า properties ชนิด FirebaseProperties ที่เมธอดรับมา
     * @return ค่าชนิด FirebaseApp
     */
    @Bean(destroyMethod = "delete")
    FirebaseApp firebaseApp(FirebaseProperties properties) {
        String authHost = System.getenv("FIREBASE_AUTH_EMULATOR_HOST");
        String firestoreHost = System.getenv("FIRESTORE_EMULATOR_HOST");
        validateMode(properties.emulator(), authHost, firestoreHost);
        FirebaseOptions.Builder options = FirebaseOptions.builder().setProjectId(properties.projectId());
        if (properties.emulator()) {
            // Placeholder credential is used only after both loopback emulator hosts are validated.
            options.setCredentials(GoogleCredentials.create(new AccessToken("emulator-only", new Date(Long.MAX_VALUE))));
        } else {
            try {
                // Let the SDK load ADC. Do not inspect, copy, log, or serialize credential contents.
                options.setCredentials(GoogleCredentials.getApplicationDefault());
            } catch (IOException exception) {
                throw new IllegalStateException("Firebase ADC could not be loaded. Check external credential configuration.");
            }
        }
        return FirebaseApp.initializeApp(options.build(), "guild-seed-finder-backend");
    }

    /**
     * ตรวจว่าโหมด emulator ตรงกับตัวแปร environment ถ้าไม่ตรงโยน IllegalStateException
     *
     * @param emulator ค่า emulator ชนิด boolean ที่เมธอดรับมา
     * @param authHost ค่า authHost ชนิด String ที่เมธอดรับมา
     * @param firestoreHost ค่า firestoreHost ชนิด String ที่เมธอดรับมา
     */
    static void validateMode(boolean emulator, String authHost, String firestoreHost) {
        if (emulator) {
            if (!isLoopbackHost(authHost) || !isLoopbackHost(firestoreHost)) {
                throw new IllegalStateException("Local profile requires both Firebase emulator hosts on loopback.");
            }
        } else if (hasText(authHost) || hasText(firestoreHost)) {
            // Admin Auth accepts unsigned emulator tokens when its emulator environment variable is set.
            throw new IllegalStateException("Live profile must not have Firebase emulator environment variables.");
        }
    }

    /**
     * เช็กว่า host เป็น localhost หรือ 127.0.0.1 พร้อม port ที่ถูกต้อง
     *
     * @param host ค่า host ชนิด String ที่เมธอดรับมา
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    private static boolean isLoopbackHost(String host) {
        if (host == null || !host.matches("(127\\.0\\.0\\.1|localhost):[0-9]{1,5}")) return false;
        int port = Integer.parseInt(host.substring(host.lastIndexOf(':') + 1));
        return port > 0 && port <= 65535;
    }

    /**
     * เช็กว่าข้อความไม่เป็น null และไม่ว่าง
     *
     * @param value ค่า value ชนิด String ที่เมธอดรับมา
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /**
     * สร้าง FirebaseAuth จาก FirebaseApp
     *
     * @param firebaseApp ค่า firebaseApp ชนิด FirebaseApp ที่เมธอดรับมา
     * @return ตัวเชื่อมต่อบริการ Firebase Authentication
     */
    @Bean
    FirebaseAuth firebaseAuth(FirebaseApp firebaseApp) {
        return FirebaseAuth.getInstance(firebaseApp);
    }

    /**
     * สร้าง Firestore ใช้ emulator ถ้าเปิดโหมด emulator ไม่เช่นนั้นใช้ของ Firebase จริง
     *
     * @param firebaseApp ค่า firebaseApp ชนิด FirebaseApp ที่เมธอดรับมา
     * @param properties ค่า properties ชนิด FirebaseProperties ที่เมธอดรับมา
     * @return ตัวเชื่อมต่อฐานข้อมูล Firestore
     */
    @Bean(destroyMethod = "close")
    Firestore firestore(FirebaseApp firebaseApp, FirebaseProperties properties) {
        if (properties.emulator()) {
            // Let the Firestore SDK configure emulator transport and credentials together.
            // Explicit NoCredentials or the Admin SDK's credential override breaks this setup.
            return FirestoreOptions.newBuilder().setProjectId(properties.projectId())
                    .setEmulatorHost(System.getenv("FIRESTORE_EMULATOR_HOST"))
                    .build().getService();
        }
        return FirestoreClient.getFirestore(firebaseApp);
    }
}
