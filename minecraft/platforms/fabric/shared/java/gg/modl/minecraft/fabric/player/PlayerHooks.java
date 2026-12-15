package gg.modl.minecraft.fabric.player;

import gg.modl.minecraft.fabric.features.FabricServerFeatures;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.level.ServerPlayer;

public final class PlayerHooks {
    private static final String COMMAND_PREFIX = "/";

    private PlayerHooks() {
    }

    public static void joined(ServerPlayer player) {
        FabricPlayerEvents.joined(player);
        FabricServerFeatures.joined(player);
    }

    public static void left(ServerPlayer player) {
        FabricServerFeatures.left(player);
        FabricPlayerEvents.left(player);
        ProxyVerdictGuard.forget(player);
    }

    public static boolean allowsChat(PlayerChatMessage message, ServerPlayer sender) {
        String text = message.signedContent();
        if (!ProxyVerdictGuard.allowsChat(sender, text)) return false;
        if (!FabricServerFeatures.allowsChat(sender)) return false;
        return FabricPlayerEvents.allowsChat(message, sender);
    }

    public static void chatDelivered(PlayerChatMessage message, ServerPlayer sender) {
        FabricPlayerEvents.delivered(message, sender);
    }

    public static boolean allowsCommand(ServerPlayer player, String command) {
        String commandLine = command.startsWith(COMMAND_PREFIX) ? command : COMMAND_PREFIX + command;
        if (!ProxyVerdictGuard.allowsCommand(player, commandLine)) return false;
        if (!FabricServerFeatures.allowsCommand(player)) return false;
        return FabricPlayerEvents.allowsCommand(player, commandLine);
    }
}
