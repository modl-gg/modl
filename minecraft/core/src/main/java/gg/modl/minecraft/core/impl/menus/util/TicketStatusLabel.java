package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.locale.LocaleManager;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public final class TicketStatusLabel {
    private static final String KEY_PREFIX = "menus.common.report_status_";

    private TicketStatusLabel() {}

    public static String of(LocaleManager locale, @Nullable String status) {
        String key = status == null ? null : localeKey(status.toLowerCase(Locale.ROOT));
        return key != null ? locale.getMessage(key) : MenuItems.COLOR_GRAY + locale.getUnknownWord();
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
