package gg.modl.minecraft.core.impl.menus.util;

import dev.simplix.cirrus.text.CirrusChatElement;
import dev.simplix.cirrus.text.LegacyColorCodes;
import gg.modl.minecraft.core.text.ChatText;

public final class CirrusText {
    private static final char AMPERSAND = '&';
    private static final char FULLWIDTH_AMPERSAND = '\uff06';
    private static final char SECTION = '\u00a7';

    private CirrusText() {}

    public static String legacy(ChatText text) {
        String legacy = text.legacyText();
        if (legacy.indexOf(AMPERSAND) < 0) return legacy;
        String translated = LegacyColorCodes.translateAmpersandCodes(legacy);
        StringBuilder escaped = new StringBuilder(legacy.length());
        for (int index = 0; index < legacy.length(); index++) {
            char character = legacy.charAt(index);
            boolean wouldBecomeACode = character == AMPERSAND && translated.charAt(index) == SECTION;
            escaped.append(wouldBecomeACode ? FULLWIDTH_AMPERSAND : character);
        }
        return escaped.toString();
    }

    public static CirrusChatElement element(ChatText text) {
        return CirrusChatElement.ofLegacyText(legacy(text));
    }
}
