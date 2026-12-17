package gg.modl.minecraft.modded.adapter.player;

import gg.modl.minecraft.core.chat.ChatSender;
import gg.modl.minecraft.core.chat.ChatService;
import gg.modl.minecraft.core.chat.CommandInterceptService;
import gg.modl.minecraft.core.command.ConnectedPlayers;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.session.PlayerSessionService;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.modded.adapter.ModdedPlatform;
import gg.modl.minecraft.modded.adapter.compat.Profiles;
import gg.modl.minecraft.modded.adapter.text.ModdedText;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.function.Supplier;

public final class ModdedPlayerEvents {
    private static volatile @Nullable ModdedPlayerEvents active;

    private final PlayerSessionService sessions;
    private final ChatService chat;
    private final CommandInterceptService commandIntercept;
    private final ChatCommandLogService commandLog;
    private final Supplier<String> serverName;
    private final PluginLogger logger;
    private final ConnectedPlayers<ServerPlayer> players;

    private ModdedPlayerEvents(PlayerSessionService sessions, ChatService chat, CommandInterceptService commandIntercept,
                               ChatCommandLogService commandLog, Supplier<String> serverName, PluginLogger logger,
                               ConnectedPlayers<ServerPlayer> players) {
        this.sessions = sessions;
        this.chat = chat;
        this.commandIntercept = commandIntercept;
        this.commandLog = commandLog;
        this.serverName = serverName;
        this.logger = logger;
        this.players = players;
    }

    public static Runnable activate(PlayerSessionService sessions, ChatService chat, CommandInterceptService commandIntercept,
                                    ChatCommandLogService commandLog, Supplier<String> serverName, PluginLogger logger,
                                    ConnectedPlayers<ServerPlayer> players) {
        ModdedPlayerEvents events = new ModdedPlayerEvents(sessions, chat, commandIntercept, commandLog, serverName, logger, players);
        active = events;
        return () -> {
            if (active == events) active = null;
        };
    }

    static void joined(ServerPlayer player) {
        ModdedPlayerEvents events = active;
        if (events == null) return;
        Futures.ignoreResult(events.sessions.handlePlayerJoin(player.getUUID(), Profiles.name(player.getGameProfile()),
                ModdedPlatform.connectionOf(player)), events.logger);
    }

    static void left(ServerPlayer player) {
        ModdedPlayerEvents events = active;
        if (events == null) return;
        events.sessions.handlePlayerDisconnect(player.getUUID(), Profiles.name(player.getGameProfile()),
                ModdedPlatform.connectionOf(player));
    }

    static boolean allowsChat(ServerPlayer sender, String message) {
        ModdedPlayerEvents events = active;
        if (events == null) return true;
        Optional<ChatSender> confirmed = events.senderOf(sender);
        if (!confirmed.isPresent()) return true;
        ChatService.Result result = events.chat.handleChat(confirmed.get(), message, false,
                reply -> sender.sendSystemMessage(ModdedText.colored(reply)));
        return result != ChatService.Result.CANCELLED;
    }

    static void delivered(ServerPlayer sender, String message) {
        ModdedPlayerEvents events = active;
        if (events == null) return;
        events.senderOf(sender).ifPresent(confirmed -> events.chat.recordChat(confirmed, message, events.serverName.get(), false));
    }

    static boolean allowsCommand(ServerPlayer player, String commandLine) {
        ModdedPlayerEvents events = active;
        if (events == null) return true;
        String name = Profiles.name(player.getGameProfile());
        events.commandLog.addCommand(player.getUUID().toString(), name, commandLine, events.serverName.get());
        CommandInterceptService.CommandResult result = events.commandIntercept.check(player.getUUID(), commandLine);
        if (result == CommandInterceptService.CommandResult.ALLOWED) return true;
        player.sendSystemMessage(ModdedText.colored(events.commandIntercept.getBlockMessage(result, player.getUUID())));
        return false;
    }

    private Optional<ChatSender> senderOf(ServerPlayer player) {
        return ChatSender.connected(players, player, player.getUUID(), Profiles.name(player.getGameProfile()));
    }
}
