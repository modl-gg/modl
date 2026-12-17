package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.IPAddress;
import gg.modl.minecraft.core.impl.http.WireTimestamps;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Objects;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class Presence {
    private static final String KEY = "menus.common.presence";
    private static final String FIRST_JOIN_KEY = "firstJoin";

    private Presence() {
    }

    public static ChatText describe(LocaleManager locale, boolean online, long sessionMillis, @Nullable Instant lastSeen,
                                    @Nullable String server) {
        Object time = online
                ? MenuItems.formatDuration(sessionMillis)
                : lastSeen != null ? MenuItems.formatDate(lastSeen) : locale.text("general.never");
        if (server == null || server.trim().isEmpty()) return locale.text(KEY, mapOf("time", time));
        return locale.text(KEY + "_on_server", mapOf("time", time, "server", server));
    }

    public static Object firstJoinText(LocaleManager locale, Account account) {
        Instant firstJoin = firstJoin(account);
        return firstJoin != null ? MenuItems.formatDate(firstJoin) : locale.text("general.unknown");
    }

    public static @Nullable Instant firstJoin(Account account) {
        Instant recorded = recordedFirstJoin(account.getData().get(FIRST_JOIN_KEY));
        if (recorded != null) return recorded;
        return account.getIpList().stream()
                .map(IPAddress::getFirstLogin)
                .filter(Objects::nonNull)
                .min(Instant::compareTo)
                .orElse(null);
    }

    private static @Nullable Instant recordedFirstJoin(@Nullable Object value) {
        if (value instanceof Number) return Instant.ofEpochMilli(((Number) value).longValue());
        if (value instanceof String) return WireTimestamps.parse((String) value);
        return null;
    }

    public static @Nullable Instant latestUsernameDate(Account account) {
        return account.getUsernames().stream()
                .map(Account.Username::getDate)
                .filter(Objects::nonNull)
                .max(Instant::compareTo)
                .orElse(null);
    }
}
