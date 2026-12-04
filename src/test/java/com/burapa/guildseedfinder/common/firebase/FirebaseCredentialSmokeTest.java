package com.burapa.guildseedfinder.common.firebase;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.cloud.FirestoreClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.fail;

/** Opt-in read-only live check. Ordinary builds do not contact Firebase. */
@EnabledIfEnvironmentVariable(named = "RUN_FIREBASE_LIVE_SMOKE", matches = "true")
class FirebaseCredentialSmokeTest {
    /** ทดสอบกรณี adcCanAuthenticateAndReadFirestoreWithoutReturningDocumentContents */
    @Test
    void adcCanAuthenticateAndReadFirestoreWithoutReturningDocumentContents() {
        FirebaseApp app = null;
        try {
            FirebaseConfiguration.validateMode(false, System.getenv("FIREBASE_AUTH_EMULATOR_HOST"), System.getenv("FIRESTORE_EMULATOR_HOST"));
            FirebaseOptions options = FirebaseOptions.builder().setProjectId("burapa-ed6dd")
                    .setCredentials(GoogleCredentials.getApplicationDefault()).build();
            app = FirebaseApp.initializeApp(options, "credential-smoke-test");
            // Existence/content is deliberately not inspected or printed; a missing document is valid.
            FirestoreClient.getFirestore(app).document("_health/connectivity").get().get(15, TimeUnit.SECONDS);
        } catch (Exception exception) {
            // Do not attach the original exception: credential parser diagnostics may contain sensitive values.
            fail("Firebase credential/connectivity check failed (" + exception.getClass().getSimpleName() + ").");
        } finally {
            if (app != null) app.delete(); // Dispose the local SDK handle; does not delete cloud resources.
        }
    }
}
