package com.burapa.guildseedfinder.migration;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StrictJsonTest {
    @Test
    void duplicateKeysAtAnyDepthAreRejectedInsteadOfKeepingTheLastOne() {
        java.lang.IllegalArgumentException top = assertThrows(IllegalArgumentException.class, () -> StrictJson.parse("{\"members\":[1],\"members\":[2,3]}"));
        assertEquals("DUPLICATE_JSON_KEY", top.getMessage());
        assertThrows(IllegalArgumentException.class, () -> StrictJson.parse("{\"a\":[{\"x\":1,\"x\":2}]}"));
    }

    @Test
    void sameKeyInDifferentObjectsAndNormalDocumentsStillParse() throws Exception {
        com.google.gson.JsonElement value = StrictJson.parse("{\"a\":{\"x\":1},\"b\":{\"x\":2},\"list\":[{\"x\":1},{\"x\":2}]}");
        assertTrue(value.isJsonObject());
        assertEquals(2, value.getAsJsonObject().getAsJsonObject("b").get("x").getAsInt());
    }

    @Test
    void trailingContentIsStillRefused() {
        assertThrows(Exception.class, () -> StrictJson.parse("{\"a\":1} {\"b\":2}"));
    }
}
