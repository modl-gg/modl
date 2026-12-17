package gg.modl.minecraft.core.impl.menus.util;

import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.core.text.ChatText;

public final class CirrusText {
    private CirrusText() {}

    public static String title(ChatText text) {
        return legacy(text);
    }

    private static String legacy(ChatText text) {
        return text.legacyText();
    }

    public static CirrusChatElement element(ChatText text) {
        return CirrusChatElement.ofLegacyText(legacy(text));
    }
}
