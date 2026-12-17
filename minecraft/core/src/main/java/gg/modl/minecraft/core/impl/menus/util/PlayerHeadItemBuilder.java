package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.IPAddress;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.NamedColor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class PlayerHeadItemBuilder {
    private final SkinTextureCache textures;

    public PlayerHeadItemBuilder() {
        this(SkinTextureCache.shared());
    }

    PlayerHeadItemBuilder(SkinTextureCache textures) {
        this.textures = textures;
    }

    public CirrusItem create(Platform platform, Account targetAccount, String targetName, UUID targetUuid) {
        LocaleManager locale = PluginServices.locale();
        String unknown = locale.getUnknownWord();
        String notAvailable = locale.getMessage("general.not_available");
        List<String> lore = new ArrayList<>();

        String firstLogin = Presence.firstJoinText(locale, targetAccount);

        CachedProfile targetProfile = PluginServices.cache().getPlayerProfile(targetUuid);
        boolean isOnline = targetProfile != null;
        boolean isBanned = targetAccount.hasActiveBan();
        boolean isMuted = targetAccount.hasActiveMute();

        boolean realIpLogged = !targetAccount.getIpList().isEmpty();

        String knownServer = null;
        if (isOnline) knownServer = platform.getPlayerServer(targetUuid);
        else {
            Object lastServer = targetAccount.getData().get("lastServer");
            if (lastServer instanceof String) knownServer = (String) lastServer;
        }
        String server = knownServer != null ? knownServer : unknown;
        String presence = Presence.describe(locale, isOnline, targetProfile != null ? targetProfile.getSessionDuration() : 0L,
                Presence.latestUsernameDate(targetAccount), knownServer);

        String location = unknown;
        if (!targetAccount.getIpList().isEmpty()) {
            IPAddress latestIp = targetAccount.getIpList().get(targetAccount.getIpList().size() - 1);
            location = location(latestIp, unknown);
        }

        String playtime = notAvailable;
        Object playtimeObj = targetAccount.getData().get("totalPlaytimeSeconds");
        long totalSeconds = 0;
        if (playtimeObj instanceof Number) totalSeconds = ((Number) playtimeObj).longValue();
        if (totalSeconds > 0) playtime = MenuItems.formatDuration(TimeUnit.SECONDS.toMillis(totalSeconds));

        Map<String, String> vars = new HashMap<>();
        vars.put("player_name", targetName);
        vars.put("uuid", targetUuid.toString());
        vars.put("first_login", firstLogin);
        vars.put("is_online", (isOnline ? NamedColor.GREEN.legacy() : NamedColor.RED.legacy()) + locale.getYesNoWord(isOnline));
        vars.put("presence", presence);
        vars.put("playtime", playtime);
        vars.put("real_ip_logged", (realIpLogged ? NamedColor.GREEN.legacy() : NamedColor.RED.legacy()) + locale.getYesNoWord(realIpLogged));
        vars.put("is_banned", (isBanned ? NamedColor.RED.legacy() : NamedColor.GREEN.legacy()) + locale.getYesNoWord(isBanned));
        vars.put("is_muted", (isMuted ? NamedColor.RED.legacy() : NamedColor.GREEN.legacy()) + locale.getYesNoWord(isMuted));
        vars.put("server", server);
        vars.put("location", location);

        List<String> loreLinesRaw = locale.getMessageList("menus.player_head.lore");
        lore.addAll(renderLoreLines(loreLinesRaw, vars, unknown));

        String title = locale.getMessage("menus.player_head.title", mapOf("player_name", targetName));

        CirrusItem headItem = CirrusItem.of(
                CirrusItemType.PLAYER_HEAD,
                CirrusChatElement.ofLegacyText(title),
                MenuItems.lore(lore)
        );

        return textures.applyOrRequest(PluginServices.cache(), headItem, targetUuid);
    }

    static String location(IPAddress address, String unknown) {
        Set<String> parts = new LinkedHashSet<>();
        for (String part : new String[] {address.getRegion(), address.getCountry()}) {
            if (part != null && !part.trim().isEmpty()) parts.add(part.trim());
        }
        return parts.isEmpty() ? unknown : String.join(", ", parts);
    }

    private static String displayValue(@Nullable String value, String fallback) {
        return value != null && !value.trim().isEmpty() ? value : fallback;
    }

    static List<String> renderLoreLines(List<String> loreLinesRaw, Map<String, String> vars, String missingValue) {
        Map<String, String> displayed = new HashMap<>();
        vars.forEach((name, value) -> displayed.put(name, displayValue(value, missingValue)));
        List<String> lore = new ArrayList<>();
        for (String line : loreLinesRaw) lore.add(MenuItems.substitute(line, displayed));
        return lore;
    }
}
