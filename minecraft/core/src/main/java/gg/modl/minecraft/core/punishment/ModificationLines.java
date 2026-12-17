package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.locale.PlayerText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class ModificationLines {
    private static final String KEY_PREFIX = "punishment_modifications.";

    private ModificationLines() {}

    public static List<String> of(LocaleManager locale, List<Modification> modifications) {
        List<String> lines = new ArrayList<>();
        for (Modification modification : modifications) {
            lines.add(headline(locale, modification));
            String reason = modification.getReason();
            if (reason != null && !reason.trim().isEmpty()) {
                lines.add(locale.getMessageWithRawValues(KEY_PREFIX + "reason",
                        mapOf("reason", PlayerText.plain(reason))));
            }
        }
        return lines;
    }

    private static String headline(LocaleManager locale, Modification modification) {
        String date = locale.formatDate(modification.getIssued());
        String type = typeLabel(locale, modification.getType());
        String issuer = modification.getIssuer();
        if (issuer == null || issuer.isEmpty()) {
            return locale.getMessageWithRawValues(KEY_PREFIX + "line_without_issuer",
                    mapOf("date", date, "type", type));
        }
        return locale.getMessageWithRawValues(KEY_PREFIX + "line",
                mapOf("date", date, "issuer", PlayerText.plain(issuer), "type", type));
    }

    private static String typeLabel(LocaleManager locale, Modification.@Nullable Type type) {
        if (type == null) return locale.getUnknownWord();
        return locale.getMessage(KEY_PREFIX + "types." + type.name().toLowerCase(Locale.ROOT));
    }
}
