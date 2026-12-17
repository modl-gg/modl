package gg.modl.minecraft.core.support;

import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.StaffAudience;
import gg.modl.minecraft.core.cache.ConnectedPlayer;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.command.NetworkConsoleRun;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.Lamp;
import revxrsal.commands.command.CommandActor;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public class FakePlatform implements Platform {
    private final List<ConnectedPlayer> connectedPlayers = new CopyOnWriteArrayList<>();
    private final Map<UUID, String> kickReasons = new ConcurrentHashMap<>();
    private final Map<PlayerConnection, String> connectionKicks = new ConcurrentHashMap<>();
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final Map<UUID, AbstractPlayer> playersByUuid = new HashMap<>();
    private final Map<String, AbstractPlayer> playersByName = new HashMap<>();
    private final Map<UUID, CirrusPlayerWrapper> wrappersByUuid = new HashMap<>();

    private final List<Runnable> scheduledTasks = new CopyOnWriteArrayList<>();
    private final AtomicInteger mainThreadScheduleCount = new AtomicInteger();
    private boolean autoRunMainThread = true;

    private final List<String> broadcasts = new CopyOnWriteArrayList<>();
    private final List<ChatText> broadcastTexts = new CopyOnWriteArrayList<>();
    private final List<Integer> chatClears = new CopyOnWriteArrayList<>();
    private final List<String> staffBroadcasts = new CopyOnWriteArrayList<>();
    private final List<ChatText> staffTextBroadcasts = new CopyOnWriteArrayList<>();
    private final List<TextMessage> sentTexts = new CopyOnWriteArrayList<>();
    private final List<Message> sentMessages = new CopyOnWriteArrayList<>();

    private final FakeNetworkConsole console = new FakeNetworkConsole();
    private final List<String> dispatchedConsoleCommands = new CopyOnWriteArrayList<>();
    private final List<String> dispatchedPlayerCommands = new CopyOnWriteArrayList<>();
    private final Map<UUID, String> playerServers = new HashMap<>();
    private final Set<String> backends = new HashSet<>();
    private final List<String> connections = new CopyOnWriteArrayList<>();
    private String serverName = "test-server";
    private boolean onlineModeAuthenticated = true;
    private Lamp<CommandActor> lamp;
    private @Nullable String commandBlockLimitation;

    public FakePlatform register(AbstractPlayer player) {
        playersByUuid.put(player.getUuid(), player);
        playersByName.put(player.getUsername(), player);
        return this;
    }

    public FakePlatform registerWrapper(UUID uuid, CirrusPlayerWrapper wrapper) {
        wrappersByUuid.put(uuid, wrapper);
        return this;
    }

    public FakePlatform withServerName(String serverName) {
        this.serverName = serverName;
        return this;
    }

    public FakePlatform withCommandBlockLimitation(String warning) {
        this.commandBlockLimitation = warning;
        return this;
    }

    @Override
    public @Nullable String commandBlockLimitation() {
        return commandBlockLimitation;
    }

    public FakePlatform autoRunMainThread(boolean autoRun) {
        this.autoRunMainThread = autoRun;
        return this;
    }

    public int mainThreadScheduleCount() {
        return mainThreadScheduleCount.get();
    }

    public void runScheduledTasks() {
        List<Runnable> pending = new ArrayList<>(scheduledTasks);
        scheduledTasks.clear();
        for (Runnable task : pending) task.run();
    }

    public List<String> broadcasts() {
        return broadcasts;
    }

    public List<Integer> chatClears() {
        return chatClears;
    }

    public List<ChatText> broadcastTexts() {
        return broadcastTexts;
    }

    public List<String> staffBroadcasts() {
        return staffBroadcasts;
    }

    public List<ChatText> staffTextBroadcasts() {
        return staffTextBroadcasts;
    }

    public ChatText lastStaffTextBroadcast() {
        return staffTextBroadcasts.isEmpty() ? null : staffTextBroadcasts.get(staffTextBroadcasts.size() - 1);
    }

    public List<TextMessage> sentTexts() {
        return sentTexts;
    }

    public ChatText lastText() {
        return sentTexts.isEmpty() ? null : sentTexts.get(sentTexts.size() - 1).text();
    }

    public UUID lastTextUuid() {
        return sentTexts.isEmpty() ? null : sentTexts.get(sentTexts.size() - 1).uuid();
    }

    public List<Message> sentMessages() {
        return sentMessages;
    }

    public String lastMessage() {
        return sentMessages.isEmpty() ? null : sentMessages.get(sentMessages.size() - 1).message();
    }

    public RecordingPluginLogger recordingLogger() {
        return logger;
    }

    @Override
    public void broadcast(String string) {
        broadcasts.add(string);
    }

    @Override
    public void broadcast(ChatText text) {
        broadcastTexts.add(text);
        broadcasts.add(text.legacyText());
    }

    @Override
    public void clearChat(int lines) {
        chatClears.add(lines);
    }

    @Override
    public void staffBroadcast(String string) {
        staffBroadcasts.add(string);
    }

    @Override
    public void staffBroadcast(ChatText text) {
        staffTextBroadcasts.add(text);
        staffBroadcasts.add(text.legacyText());
    }

    @Override
    public void staffBroadcast(String string, StaffAudience audience) {
        staffBroadcasts.add(string);
        for (UUID recipient : playersByUuid.keySet()) {
            if (audience.includes(recipient)) sentMessages.add(new Message(recipient, string));
        }
    }

    @Override
    public void staffBroadcast(ChatText text, StaffAudience audience) {
        staffTextBroadcasts.add(text);
        staffBroadcasts.add(text.legacyText());
        for (UUID recipient : playersByUuid.keySet()) {
            if (audience.includes(recipient)) sendMessage(recipient, text);
        }
    }

    @Override
    public void sendMessage(UUID uuid, String message) {
        sentMessages.add(new Message(uuid, message));
    }

    @Override
    public void sendMessage(UUID uuid, ChatText message) {
        sentTexts.add(new TextMessage(uuid, message));
        sentMessages.add(new Message(uuid, message.legacyText()));
    }

    @Override
    public void setStaffAudience(StaffAudience staffAudience) {
    }

    @Override
    public CirrusPlayerWrapper getPlayerWrapper(UUID uuid) {
        return wrappersByUuid.get(uuid);
    }

    @Override
    public int getMaxPlayers() {
        return 0;
    }

    @Override
    public void kickPlayer(AbstractPlayer player, String reason) {
        kickReasons.put(player.getUuid(), reason);
    }

    public @Nullable String kickReason(UUID uuid) {
        return kickReasons.get(uuid);
    }

    @Override
    public void kick(PlayerConnection connection, String reason) {
        connectionKicks.put(connection, reason);
    }

    public @Nullable String kickReason(PlayerConnection connection) {
        return connectionKicks.get(connection);
    }

    public boolean kickedNobody() {
        return kickReasons.isEmpty() && connectionKicks.isEmpty();
    }

    @Override
    public boolean isOnline(UUID uuid) {
        return playersByUuid.containsKey(uuid);
    }

    @Override
    public AbstractPlayer getAbstractPlayer(UUID uuid, boolean queryMojang) {
        return playersByUuid.get(uuid);
    }

    @Override
    public AbstractPlayer getAbstractPlayer(String username, boolean queryMojang) {
        return playersByName.get(username);
    }

    public void connect(ConnectedPlayer player) {
        connectedPlayers.add(player);
    }

    @Override
    public Collection<ConnectedPlayer> getConnectedPlayers() {
        return Collections.unmodifiableList(new ArrayList<>(connectedPlayers));
    }

    @Override
    public Collection<AbstractPlayer> getOnlinePlayers() {
        return Collections.unmodifiableCollection(playersByUuid.values());
    }

    @Override
    public AbstractPlayer getPlayer(UUID uuid) {
        return playersByUuid.get(uuid);
    }

    @Override
    public Lamp<? extends CommandActor> buildLamp(Consumer<Lamp.Builder<? extends CommandActor>> configurator) {
        Lamp.Builder<CommandActor> builder = Lamp.builder();
        configurator.accept(builder);
        lamp = builder.build();
        return lamp;
    }

    @Override
    public CommandActor networkConsoleActor(Lamp<? extends CommandActor> lamp, NetworkConsoleRun run) {
        return console.forRun(run);
    }

    public FakeCommandActor console() {
        return console;
    }

    public List<String> dispatchedConsoleCommands() {
        return dispatchedConsoleCommands;
    }

    public List<String> dispatchedPlayerCommands() {
        return dispatchedPlayerCommands;
    }

    @Override
    public void dispatchConsoleCommand(String command) {
        dispatchedConsoleCommands.add(command);
    }

    @Override
    public void dispatchPlayerCommand(UUID uuid, String command) {
        dispatchedPlayerCommands.add(command);
    }

    @Override
    public String getPlayerServer(UUID uuid) {
        String server = playerServers.get(uuid);
        return server != null ? server : serverName;
    }

    public FakePlatform onServer(UUID uuid, String server) {
        playerServers.put(uuid, server);
        return this;
    }

    public FakePlatform withBackend(String server) {
        backends.add(server);
        return this;
    }

    public List<String> connections() {
        return connections;
    }

    @Override
    public boolean connectToServer(UUID player, String serverName) {
        if (!playersByUuid.containsKey(player) || !backends.contains(serverName)) return false;
        connections.add(player + "->" + serverName);
        return true;
    }

    public Lamp<CommandActor> lamp() {
        return lamp;
    }

    @Override
    public void runOnMainThread(Runnable task) {
        mainThreadScheduleCount.incrementAndGet();
        if (autoRunMainThread) {
            task.run();
        } else {
            scheduledTasks.add(task);
        }
    }

    @Override
    public PluginLogger getLogger() {
        return logger;
    }

    @Override
    public void log(String msg) {
        logger.info(msg);
    }

    @Override
    public String getServerVersion() {
        return "test";
    }

    @Override
    public String getPlatformType() {
        return "test";
    }

    @Override
    public String getServerName() {
        return serverName;
    }

    @Override
    public File getDataFolder() {
        return null;
    }

    @Override
    public boolean isPluginEnabled(String name) {
        return false;
    }

    @Override
    public boolean assignsOfflineUuids() {
        return false;
    }

    @Override
    public boolean isOnlineModeAuthenticated(UUID player) {
        return onlineModeAuthenticated;
    }

    public void setOnlineModeAuthenticated(boolean onlineModeAuthenticated) {
        this.onlineModeAuthenticated = onlineModeAuthenticated;
    }

    public static final class TextMessage {
        private final UUID uuid;
        private final ChatText text;

        public TextMessage(UUID uuid, ChatText text) {
            this.uuid = uuid;
            this.text = text;
        }

        public UUID uuid() {
            return uuid;
        }

        public ChatText text() {
            return text;
        }
    }

    public static final class Message {
        private final UUID uuid;
        private final String message;

        public Message(UUID uuid, String message) {
            this.uuid = uuid;
            this.message = message;
        }

        public UUID uuid() {
            return uuid;
        }

        public String message() {
            return message;
        }
    }
}
