package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class ModificationLines {
    private static final String KEY_PREFIX = "punishment_modifications.";

    private ModificationLines() {}

    public static List<ChatText> of(LocaleManager locale, List<Modification> modifications) {
        List<ChatText> lines = new ArrayList<>();
        for (Modification modification : modifications) {
            lines.add(headline(locale, modification));
            String reason = modification.getReason();
            if (reason != null && !reason.trim().isEmpty()) {
                lines.add(locale.text(KEY_PREFIX + "reason", mapOf("reason", ChatText.value(reason))));
            }
        }
        return lines;
    }

    private static ChatText headline(LocaleManager locale, Modification modification) {
        ChatText date = locale.formatDate(modification.getIssued());
        ChatText type = typeLabel(locale, modification.getType());
        String issuer = modification.getIssuer();
        if (issuer == null || issuer.isEmpty()) {
            return locale.text(KEY_PREFIX + "line_without_issuer", mapOf("date", date, "type", type));
        }
        return locale.text(KEY_PREFIX + "line", mapOf("date", date, "issuer", ChatText.value(issuer), "type", type));
    }

    private static ChatText typeLabel(LocaleManager locale, Modification.@Nullable Type type) {
        if (type == null) return locale.unknownWord();
        return locale.text(KEY_PREFIX + "types." + type.name().toLowerCase(Locale.ROOT));
    }
}
