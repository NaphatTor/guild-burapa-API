package com.burapa.guildseedfinder.flower.service;

import com.burapa.guildseedfinder.flower.Model.FlowerName;

import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FlowerNameTest {
    // Invisible characters are built from code points so no raw control character lives in this source file.
    private static final String NBSP = String.valueOf((char) 0xA0);
    private static final String IDEOGRAPHIC_SPACE = String.valueOf((char) 0x3000);
    private static final String ZERO_WIDTH_SPACE = String.valueOf((char) 0x200B);
    private static final String BOM = String.valueOf((char) 0xFEFF);
    private static final String NUL = String.valueOf((char) 0);
    private static final String BEL = String.valueOf((char) 7);
    private static final String ZWJ = String.valueOf((char) 0x200D);

    /** ทดสอบกรณี whitespaceCaseAndUnicodeCompositionShareOneId */
    @Test
    void whitespaceCaseAndUnicodeCompositionShareOneId() {
        String left = FlowerName.normalize("  CAFÉ  Blue  ");
        String right = FlowerName.normalize("café\tblue");
        assertEquals("café blue", left);
        assertEquals(left, right);
        assertEquals(FlowerName.id(left), FlowerName.id(right));
        assertFalse(FlowerName.id(left).contains("/"));
    }

    /** ทดสอบกรณี nonBreakingSpaceAndIdeographicSpaceAreStrippedSoNoDuplicateFlowerAppears */
    @Test
    void nonBreakingSpaceAndIdeographicSpaceAreStrippedSoNoDuplicateFlowerAppears() {
        assertEquals("rose", FlowerName.normalize(NBSP + "Rose"));
        assertEquals("rose", FlowerName.normalize("Rose" + NBSP));
        assertEquals(FlowerName.id(FlowerName.normalize("Rose")), FlowerName.id(FlowerName.normalize(NBSP + "Rose" + IDEOGRAPHIC_SPACE)));
        assertEquals("Red Rose", FlowerName.display(NBSP + "Red" + NBSP + NBSP + "Rose" + IDEOGRAPHIC_SPACE));
        assertThrows(InvalidRequestException.class, () -> FlowerName.normalize(NBSP + IDEOGRAPHIC_SPACE));
    }

    /** ทดสอบกรณี invisibleCharactersDoNotCreateLookAlikeFlowersAndEmojiJoinersSurvive */
    @Test
    void invisibleCharactersDoNotCreateLookAlikeFlowersAndEmojiJoinersSurvive() {
        String plain = FlowerName.id(FlowerName.normalize("Rose"));
        assertEquals(plain, FlowerName.id(FlowerName.normalize(ZERO_WIDTH_SPACE + "Rose")));
        assertEquals(plain, FlowerName.id(FlowerName.normalize(BOM + "Ro" + BEL + "se" + NUL)));
        assertThrows(InvalidRequestException.class, () -> FlowerName.normalize(ZERO_WIDTH_SPACE));
        assertThrows(InvalidRequestException.class, () -> FlowerName.normalize(NUL + BEL));
        String family = new StringBuilder().appendCodePoint(0x1F468).append(ZWJ).appendCodePoint(0x1F469).toString();
        assertEquals(family, FlowerName.display(family));
    }

    /** ทดสอบกรณี lengthLimitCountsCharactersSoFiftyOneEmojiAreAccepted */
    @Test
    void lengthLimitCountsCharactersSoFiftyOneEmojiAreAccepted() {
        String emoji = new StringBuilder().appendCodePoint(0x1F338).toString();
        assertDoesNotThrow(() -> FlowerName.normalize(emoji.repeat(100)));
        assertThrows(InvalidRequestException.class, () -> FlowerName.normalize(emoji.repeat(101)));
    }

    /** ทดสอบกรณี loneSurrogateIsRejectedButAValidPairIsKept */
    @Test
    void loneSurrogateIsRejectedButAValidPairIsKept() {
        String lone = String.valueOf((char) 0xD800), pair = new StringBuilder().appendCodePoint(0x1F338).toString();
        assertThrows(InvalidRequestException.class, () -> FlowerName.normalize(lone));
        assertThrows(InvalidRequestException.class, () -> FlowerName.normalize("a" + String.valueOf((char) 0xDC00) + "b"));
        assertEquals(pair, FlowerName.normalize(pair));
    }

    /** ทดสอบกรณี emptyNameIsRejected */
    @Test
    void emptyNameIsRejected() {
        assertThrows(InvalidRequestException.class, () -> FlowerName.normalize(null));
        assertThrows(InvalidRequestException.class, () -> FlowerName.normalize("  \t  "));
    }
}
