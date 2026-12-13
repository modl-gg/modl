package gg.modl.minecraft.fabric;

import gg.modl.minecraft.fabric.command.FabricCommands;
import gg.modl.minecraft.fabric.compat.VerdictPayloads;
import gg.modl.minecraft.fabric.features.FabricServerCommands;
import gg.modl.minecraft.fabric.features.FabricWorldGuards;
import gg.modl.minecraft.fabric.menu.FabricMenus;
import gg.modl.minecraft.fabric.player.PlayerHooks;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

final class FabricEvents {
    private FabricEvents() {
    }

    static void register(FabricModl modl, FabricServer server, FabricCommands commands, FabricServerCommands serverCommands,
                         FabricMenus menus) {
        ServerLifecycleEvents.SERVER_STARTED.register(modl::serverStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(stopping -> modl.serverStopping());
        ServerTickEvents.END_SERVER_TICK.register(ticked -> modl.serverTick());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, joined) -> {
            server.joined(handler);
            PlayerHooks.joined(handler.player);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, left) -> {
            PlayerHooks.left(handler.player);
            menus.left(handler.player.getUUID());
            server.left(handler);
        });
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> PlayerHooks.allowsChat(message, sender));
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> PlayerHooks.chatDelivered(message, sender));
        commands.listenForDispatchers();
        serverCommands.listenForDispatchers();
        VerdictPayloads.listen();
        FabricWorldGuards.register();
    }
}
