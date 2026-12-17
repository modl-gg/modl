package gg.modl.minecraft.core.support;

import gg.modl.minecraft.core.text.ChatText;

import java.util.ArrayList;
import java.util.List;

public final class LegacyLines {
    private LegacyLines() {
    }

    public static List<String> of(List<ChatText> lines) {
        List<String> rendered = new ArrayList<>(lines.size());
        for (ChatText line : lines) rendered.add(line.legacyText());
        return rendered;
    }
}
