package gg.modl.minecraft.core.menu.punishment;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public final class OffenseLevelText {
    private static final String KEY = "standing_gui.status_display.";

    private OffenseLevelText() {
    }

    public static ChatText of(LocaleManager locale, @Nullable String level) {
        if (level == null || level.trim().isEmpty()) return locale.unknownWord();
        String key = KEY + capitalized(level.trim());
        return locale.hasMessage(key) ? locale.text(key) : ChatText.literal(level).colored(NamedColor.GRAY);
    }

    public static String capitalized(String level) {
        if (level.isEmpty()) return level;
        return level.substring(0, 1).toUpperCase(Locale.ROOT) + level.substring(1).toLowerCase(Locale.ROOT);
    }
}
