package gg.modl.minecraft.core.service.sync;

import java.util.Locale;

enum IssuedAction {
    KICK("punishment_issued.kick"),
    BAN("punishment_issued.ban"),
    MUTE("punishment_issued.mute"),
    OTHER("punishment_issued.other");

    private final String localeKey;

    IssuedAction(String localeKey) {
        this.localeKey = localeKey;
    }

    String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }

    String localeKey() {
        return localeKey;
    }

    static IssuedAction fromWire(String wireName) {
        for (IssuedAction action : values()) {
            if (action.wireName().equalsIgnoreCase(wireName)) return action;
        }
        return OTHER;
    }
}
