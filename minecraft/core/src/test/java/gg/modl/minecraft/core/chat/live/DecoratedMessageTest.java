package gg.modl.minecraft.core.chat.live;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DecoratedMessageTest {
    @Test
    void aPrefixASuffixAndTheSameTextKeepTheMessage() {
        assertTrue(DecoratedMessage.keeps("so rude", "so rude"));
        assertTrue(DecoratedMessage.keeps("so rude", "[VIP] so rude"));
        assertTrue(DecoratedMessage.keeps("so rude", "so rude :)"));
        assertTrue(DecoratedMessage.keeps("ass", "class ass"));
    }

    @Test
    void wordsThatOnlyContainTheMessageOrReplaceItDoNotKeepIt() {
        assertFalse(DecoratedMessage.keeps("ass", "class dismissed"));
        assertFalse(DecoratedMessage.keeps("so rude", "so ****"));
        assertFalse(DecoratedMessage.keeps("so rude", ""));
    }
}
