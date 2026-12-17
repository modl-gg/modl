package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public final class TicketStatusLabel {
    private static final String KEY_PREFIX = "menus.common.report_status_";

    private TicketStatusLabel() {}

    public static ChatText of(LocaleManager locale, @Nullable String status) {
        String key = status == null ? null : localeKey(status.toLowerCase(Locale.ROOT));
        return key != null ? locale.text(key) : locale.text("general.unknown").colored(NamedColor.GRAY);
    }

    private static @Nullable String localeKey(String status) {
        switch (status) {
            case "open":
            case "closed":
            case "unfinished":
                return KEY_PREFIX + status;
            default:
                return null;
        }
    }
}
