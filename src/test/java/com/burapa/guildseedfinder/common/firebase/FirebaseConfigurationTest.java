package com.burapa.guildseedfinder.common.firebase;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class FirebaseConfigurationTest {
    /** ทดสอบกรณี localRequiresBothLoopbackEmulators */
    @Test
    void localRequiresBothLoopbackEmulators() {
        assertDoesNotThrow(() -> FirebaseConfiguration.validateMode(true, "127.0.0.1:9099", "localhost:8080"));
        assertThrows(IllegalStateException.class, () -> FirebaseConfiguration.validateMode(true, null, "127.0.0.1:8080"));
        assertThrows(IllegalStateException.class, () -> FirebaseConfiguration.validateMode(true, "0.0.0.0:9099", "127.0.0.1:8080"));
        assertThrows(IllegalStateException.class, () -> FirebaseConfiguration.validateMode(true, "127.0.0.1:9099", "127.0.0.1:70000"));
    }

    /** ทดสอบกรณี liveRejectsAnyEmulatorConfiguration */
    @Test
    void liveRejectsAnyEmulatorConfiguration() {
        assertDoesNotThrow(() -> FirebaseConfiguration.validateMode(false, null, null));
        assertThrows(IllegalStateException.class, () -> FirebaseConfiguration.validateMode(false, "127.0.0.1:9099", null));
        assertThrows(IllegalStateException.class, () -> FirebaseConfiguration.validateMode(false, null, "127.0.0.1:8080"));
    }

    /** ทดสอบกรณี onlyBurapaProjectIsAccepted */
    @Test
    void onlyBurapaProjectIsAccepted() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            assertTrue(validator.validate(new FirebaseProperties("burapa-ed6dd", false)).isEmpty());
            assertFalse(validator.validate(new FirebaseProperties("another-project", false)).isEmpty());
            assertFalse(validator.validate(new FirebaseProperties(null, false)).isEmpty());
        }
    }
}
