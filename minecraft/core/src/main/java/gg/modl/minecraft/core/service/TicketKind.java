package gg.modl.minecraft.core.service;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;

public enum TicketKind {
    REPORT("report"),
    CHAT_REPORT("chat_report"),
    SUPPORT("support"),
    BUG("bug"),
    APPLICATION("application");

    private final String localeKey;

    TicketKind(String localeKeySuffix) {
        this.localeKey = "messages.ticket_types." + localeKeySuffix;
    }

    public ChatText displayName(LocaleManager locale) {
        return locale.text(localeKey + ".name");
    }

    public ChatText inlineName(LocaleManager locale) {
        return locale.text(localeKey + ".inline");
    }
}
