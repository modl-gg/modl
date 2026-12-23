package gg.modl.minecraft.core.util;

import gg.modl.minecraft.core.command.ChatTextActor;
import revxrsal.commands.command.CommandActor;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.locale.LocaleManager;

import java.util.UUID;

public final class CommandUtil {
    private CommandUtil() {
    }

    public static boolean isConsole(CommandActor actor) {
        return CommandOrigin.of(actor).actsAsConsole();
    }

    public static boolean rendersAsText(CommandActor actor, Platform platform, boolean printMode) {
        return printMode || isConsole(actor) || !platform.areMenusAvailable();
    }

    public static String resolveActorName(CommandActor actor, Cache cache, Platform platform) {
        if (isConsole(actor))
            return Constants.DEFAULT_CONSOLE_NAME;
        String panelName = cache.getStaffDisplayName(actor.uniqueId());
        if (panelName != null)
            return panelName;
        AbstractPlayer player = platform.getAbstractPlayer(actor.uniqueId());
        return player != null ? player.getUsername() : actor.name();
    }

    public static String resolveIssuingServer(CommandActor actor, Platform platform) {
        return isConsole(actor) ? platform.getServerName() : platform.getPlayerServer(actor.uniqueId());
    }

    public static String resolveSenderName(UUID uuid, Cache cache, Platform platform) {
        String name = cache.getStaffDisplayName(uuid);
        if (name != null)
            return name;
        AbstractPlayer player = platform.getAbstractPlayer(uuid);
        if (player != null)
            return player.getUsername();
        return Constants.DEFAULT_STAFF_NAME;
    }

    public static Void handleApiError(CommandActor actor, Throwable throwable, LocaleManager localeManager) {
        return handleException(actor, throwable, localeManager, "general.punishment_error");
    }

    public static Void handleException(CommandActor actor, Throwable throwable, LocaleManager localeManager) {
        return handleException(actor, throwable, localeManager, "player_lookup.error");
    }

    public static Void handleException(CommandActor actor, Throwable throwable, LocaleManager localeManager,
            String errorKey) {
        ChatTextActor.reply(actor, ApiFailures.describe(localeManager, errorKey, throwable));
        return null;
    }
}

