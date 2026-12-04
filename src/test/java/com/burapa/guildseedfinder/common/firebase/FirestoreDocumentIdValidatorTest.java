package com.burapa.guildseedfinder.common.firebase;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FirestoreDocumentIdValidatorTest {
    /** ทดสอบกรณี reservedFirestoreNamesAreNotUsable */
    @Test
    void reservedFirestoreNamesAreNotUsable() {
        for (String bad : new String[] {null, "", ".", "..", "____", "__x__", "__abc__"}) assertFalse(FirestoreDocumentIdValidator.usable(bad), String.valueOf(bad));
    }

    /** ทดสอบกรณี ordinaryAndNearMissNamesAreUsable */
    @Test
    void ordinaryAndNearMissNamesAreUsable() {
        for (String ok : new String[] {"abc", "a.b", "__x", "x__", "___", "_a_", "member-1"}) assertTrue(FirestoreDocumentIdValidator.usable(ok), ok);
    }
}
