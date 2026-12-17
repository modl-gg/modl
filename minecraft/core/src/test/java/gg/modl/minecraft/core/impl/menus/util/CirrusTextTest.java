package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CirrusTextTest {

    @Test
    void anAmpersandThatIsNoCodeStaysAsTyped() {
        assertEquals("\u00a77Hacking & griefing", CirrusText.legacy(ChatText.literal("Hacking & griefing").colored(NamedColor.GRAY)));
    }

    @Test
    void anAmpersandThatCirrusWouldReadAsACodeIsShownAsText() {
        assertEquals("\u00a77R\uff06D \uff06cred", CirrusText.legacy(ChatText.literal("R&D &cred").colored(NamedColor.GRAY)));
    }

    @Test
    void anAmpersandAtTheEndOfOneValueAndACodeLetterStartingTheNextIsShownAsText() {
        ChatText joined = ChatText.literal("tom&").append(ChatText.literal("c"));

        assertEquals("tom\uff06c", CirrusText.legacy(joined));
        assertEquals("tom\uff06c", CirrusText.element(joined).asLegacyText());
    }
}
