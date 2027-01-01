package gg.modl.minecraft.modded.adapter.player;

import gg.modl.minecraft.modded.adapter.features.ModdedServerFeatures;
import net.minecraft.server.level.ServerPlayer;

public final class PlayerHooks {
    private static final String COMMAND_PREFIX = "/";

    private PlayerHooks() {
    }

    public static void joined(ServerPlayer player) {
        ModdedPlayerEvents.joined(player);
        ModdedServerFeatures.joined(player);
    }

    public static void left(ServerPlayer player) {
        ModdedServerFeatures.left(player);
        ModdedPlayerEvents.left(player);
        ProxyVerdictGuard.forget(player);
    }

    public static boolean allowsChat(ServerPlayer sender, String message) {
        if (!ProxyVerdictGuard.allowsChat(sender, message)) return false;
        if (!ModdedServerFeatures.allowsChat(sender)) return false;
        return ModdedPlayerEvents.allowsChat(sender, message);
    }

    public static void chatDelivered(ServerPlayer sender, String message) {
        ModdedPlayerEvents.delivered(sender, message);
    }

    public static boolean allowsCommand(ServerPlayer player, String command) {
        String commandLine = command.startsWith(COMMAND_PREFIX) ? command : COMMAND_PREFIX + command;
        if (!ProxyVerdictGuard.allowsCommand(player, commandLine)) return false;
        if (!ModdedServerFeatures.allowsCommand(player, commandLine)) return false;
        return ModdedPlayerEvents.allowsCommand(player, commandLine);
    }
}
