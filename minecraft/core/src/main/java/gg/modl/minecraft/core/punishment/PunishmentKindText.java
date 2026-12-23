package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class PunishmentKindText {
    private static final String KEY = "menus.punishment_kind.";
    private static final String KICK = "kick", MUTE = "mute", BAN = "ban";
    private static final Map<Integer, String> ADMINISTRATIVE_KINDS = administrativeKinds();
    private static final Set<String> ACTION_KINDS = new HashSet<>(Arrays.asList(KICK, MUTE, BAN));

    private PunishmentKindText() {
    }

    public static ChatText ofOrdinal(LocaleManager locale, int ordinal) {
        String kind = ADMINISTRATIVE_KINDS.get(ordinal);
        return kind != null ? locale.text(KEY + kind) : locale.unknownWord();
    }

    public static ChatText kindOf(LocaleManager locale, Punishment punishment) {
        if (punishment.isKickType()) return locale.text(KEY + KICK);
        if (punishment.isBanType()) return locale.text(KEY + BAN);
        if (punishment.isMuteType()) return locale.text(KEY + MUTE);
        return ChatText.empty();
    }

    public static ChatText typeName(LocaleManager locale, Punishment punishment) {
        String ownerName = punishment.getTypeName();
        if (ownerName != null) return ChatText.literal(ownerName);
        ChatText kind = kindOf(locale, punishment);
        return kind.isEmpty() ? locale.unknownWord() : kind;
    }

    public static ChatText ofWord(LocaleManager locale, @Nullable String word) {
        String kind = word == null ? "" : word.trim().toLowerCase(Locale.ROOT);
        return ACTION_KINDS.contains(kind) ? locale.text(KEY + kind) : locale.unknownWord();
    }

    private static Map<Integer, String> administrativeKinds() {
        Map<Integer, String> kinds = new HashMap<>();
        kinds.put(PunishmentTypeClassifier.ORDINAL_KICK, KICK);
        kinds.put(PunishmentTypeClassifier.ORDINAL_MUTE, MUTE);
        kinds.put(PunishmentTypeClassifier.ORDINAL_BAN, BAN);
        kinds.put(PunishmentTypeClassifier.ORDINAL_SECURITY_BAN, "security_ban");
        kinds.put(PunishmentTypeClassifier.ORDINAL_LINKED_BAN, "linked_ban");
        kinds.put(PunishmentTypeClassifier.ORDINAL_BLACKLIST, "blacklist");
        return Collections.unmodifiableMap(kinds);
    }
}
