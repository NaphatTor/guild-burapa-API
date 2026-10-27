package com.burapa.guildseedfinder.flower;

import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FlowerNameTest {
    @Test
    void whitespaceCaseAndUnicodeCompositionShareOneId() {
        String left = FlowerName.normalize("  CAFÉ  Blue  ");
        String right = FlowerName.normalize("cafe\u0301\tblue");
        assertEquals("café blue", left);
        assertEquals(left, right);
        assertEquals(FlowerName.id(left), FlowerName.id(right));
        assertFalse(FlowerName.id(left).contains("/"));
    }

    @Test
    void emptyNameIsRejected() {
        assertThrows(InvalidRequestException.class, () -> FlowerName.normalize(null));
        assertThrows(InvalidRequestException.class, () -> FlowerName.normalize("  \t  "));
    }
}
