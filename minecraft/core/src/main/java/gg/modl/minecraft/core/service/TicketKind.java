package gg.modl.minecraft.core.service;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;

public enum TicketKind {
    REPORT("report", "player"),
    CHAT_REPORT("chat_report", "chat"),
    SUPPORT("support", "support"),
    BUG("bug", "bug"),
    APPLICATION("application", "application");

    public static final String PRIORITY = "normal";

    private final String localeKey;
    private final String ticketType;

    TicketKind(String localeKeySuffix, String ticketType) {
        this.localeKey = "messages.ticket_types." + localeKeySuffix;
        this.ticketType = ticketType;
    }

    public String ticketType() {
        return ticketType;
    }

    public ChatText displayName(LocaleManager locale) {
        return locale.text(localeKey + ".name");
    }

    public ChatText inlineName(LocaleManager locale) {
        return locale.text(localeKey + ".inline");
    }
}
