package gg.modl.minecraft.fabric.player;

import gg.modl.minecraft.core.chat.ChatService;
import gg.modl.minecraft.core.chat.CommandInterceptService;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.session.PlayerSessionService;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.fabric.FabricPlatform;
import gg.modl.minecraft.fabric.compat.Profiles;
import gg.modl.minecraft.fabric.text.FabricText;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

public final class FabricPlayerEvents {
    private static volatile @Nullable FabricPlayerEvents active;

    private final PlayerSessionService sessions;
    private final ChatService chat;
    private final CommandInterceptService commandIntercept;
    private final ChatCommandLogService commandLog;
    private final Supplier<String> serverName;
    private final PluginLogger logger;

    private FabricPlayerEvents(PlayerSessionService sessions, ChatService chat, CommandInterceptService commandIntercept,
                               ChatCommandLogService commandLog, Supplier<String> serverName, PluginLogger logger) {
        this.sessions = sessions;
        this.chat = chat;
        this.commandIntercept = commandIntercept;
        this.commandLog = commandLog;
        this.serverName = serverName;
        this.logger = logger;
    }

    public static Runnable activate(PlayerSessionService sessions, ChatService chat, CommandInterceptService commandIntercept,
                                    ChatCommandLogService commandLog, Supplier<String> serverName, PluginLogger logger) {
        FabricPlayerEvents events = new FabricPlayerEvents(sessions, chat, commandIntercept, commandLog, serverName, logger);
        active = events;
        return () -> {
            if (active == events) active = null;
        };
    }

    static void joined(ServerPlayer player) {
        FabricPlayerEvents events = active;
        if (events == null) return;
        Futures.ignoreResult(events.sessions.handlePlayerJoin(player.getUUID(), Profiles.name(player.getGameProfile()),
                FabricPlatform.connectionOf(player)), events.logger);
    }

    static void left(ServerPlayer player) {
        FabricPlayerEvents events = active;
        if (events == null) return;
        events.sessions.handlePlayerDisconnect(player.getUUID(), Profiles.name(player.getGameProfile()),
                FabricPlatform.connectionOf(player));
    }

    static boolean allowsChat(PlayerChatMessage message, ServerPlayer sender) {
        FabricPlayerEvents events = active;
        if (events == null) return true;
        String name = Profiles.name(sender.getGameProfile());
        String text = message.signedContent();
        ChatService.Result result = events.chat.handleChat(sender.getUUID(), name, text, false,
                reply -> sender.sendSystemMessage(FabricText.plain(reply)));
        boolean allowed = result != ChatService.Result.CANCELLED;
        if (!allowed) events.chat.recordChat(sender.getUUID(), name, text, events.serverName.get(), true);
        return allowed;
    }

    static void delivered(PlayerChatMessage message, ServerPlayer sender) {
        FabricPlayerEvents events = active;
        if (events == null) return;
        events.chat.recordChat(sender.getUUID(), Profiles.name(sender.getGameProfile()), message.signedContent(),
                events.serverName.get(), false);
    }

    static boolean allowsCommand(ServerPlayer player, String commandLine) {
        FabricPlayerEvents events = active;
        if (events == null) return true;
        String name = Profiles.name(player.getGameProfile());
        events.commandLog.addCommand(player.getUUID().toString(), name, commandLine, events.serverName.get());
        CommandInterceptService.CommandResult result = events.commandIntercept.check(player.getUUID(), commandLine);
        if (result == CommandInterceptService.CommandResult.ALLOWED) return true;
        player.sendSystemMessage(FabricText.plain(events.commandIntercept.getBlockMessage(result, player.getUUID())));
        return false;
    }
}
