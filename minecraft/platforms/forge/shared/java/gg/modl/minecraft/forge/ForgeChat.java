package gg.modl.minecraft.forge;

import gg.modl.minecraft.modded.adapter.ServerEvents;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

public final class ForgeChat {
    private static volatile @Nullable ServerEvents events;

    private ForgeChat() {
    }

    static void listen(ServerEvents events) {
        ForgeChat.events = events;
    }

    public static boolean allows(ServerPlayer sender, String message) {
        @Nullable ServerEvents current = events;
        return current == null || current.allowsChat(sender, message);
    }

    public static void delivered(ServerPlayer sender, String message) {
        @Nullable ServerEvents current = events;
        if (current != null) current.chatDelivered(sender, message);
    }
}
