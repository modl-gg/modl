package gg.modl.minecraft.core.impl.menus.util;

import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.core.text.ChatText;

import java.util.ArrayList;
import java.util.List;

public final class CirrusText {
    private CirrusText() {}

    public static String legacy(ChatText text) {
        return text.legacyText();
    }

    public static List<String> legacy(List<ChatText> lines) {
        List<String> rendered = new ArrayList<>(lines.size());
        for (ChatText line : lines) rendered.add(legacy(line));
        return rendered;
    }

    public static CirrusChatElement element(ChatText text) {
        return CirrusChatElement.ofLegacyText(legacy(text));
    }
}
