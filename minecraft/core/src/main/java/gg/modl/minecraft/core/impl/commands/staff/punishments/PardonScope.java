package gg.modl.minecraft.core.impl.commands.staff.punishments;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

public enum PardonScope {
    ANY(null, "punishment_words.type_punishment"),
    BAN("ban", "punishment_words.type_ban"),
    MUTE("mute", "punishment_words.type_mute");

    private final @Nullable String wireType;
    private final String wordKey;

    PardonScope(@Nullable String wireType, String wordKey) {
        this.wireType = wireType;
        this.wordKey = wordKey;
    }

    public @Nullable String wireType() {
        return wireType;
    }

    public ChatText word(LocaleManager locale) {
        return locale.text(wordKey);
    }
}
