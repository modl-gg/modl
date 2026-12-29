package gg.modl.minecraft.modded.adapter.player;

import gg.modl.minecraft.core.chat.verdict.ProxyChatVerdicts;
import gg.modl.minecraft.core.chat.verdict.ProxyVerdictChannel;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

public final class ProxyVerdictGuard {
    private static volatile @Nullable ProxyChatVerdicts verdicts;

    private ProxyVerdictGuard() {
    }

    public static void activate(ProxyForwarding forwarding) {
        verdicts = forwarding.forwardsIdentitiesVerifiedByASharedSecret() ? new ProxyChatVerdicts() : null;
    }

    public static void deactivate() {
        ProxyChatVerdicts current = verdicts;
        verdicts = null;
        if (current != null) current.clear();
    }

    public static void received(ServerPlayer player, byte[] payload) {
        ProxyChatVerdicts current = verdicts;
        if (current != null) current.recordPayload(player.getUUID(), payload);
    }

    static boolean allowsChat(ServerPlayer player, String text) {
        ProxyChatVerdicts current = verdicts;
        return current == null || !current.consumeDenial(player.getUUID(), ProxyVerdictChannel.CHAT, text);
    }

    static boolean allowsCommand(ServerPlayer player, String commandLine) {
        ProxyChatVerdicts current = verdicts;
        return current == null || !current.consumeDenial(player.getUUID(), ProxyVerdictChannel.COMMAND, commandLine);
    }

    static void forget(ServerPlayer player) {
        ProxyChatVerdicts current = verdicts;
        if (current != null) current.forget(player.getUUID());
    }
}
