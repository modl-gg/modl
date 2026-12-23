package gg.modl.minecraft.modded.adapter;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.modded.adapter.compat.Profiles;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class ModdedServer {
    private final PluginLogger logger;
    private final PriorityQueue<DelayedTask> delayed = new PriorityQueue<>();
    private final ConcurrentMap<UUID, ServerGamePacketListenerImpl> online = new ConcurrentHashMap<>();
    private volatile Lifecycle lifecycle = new BeforeStart();
    private long currentTick;
    private long sequence;

    public ModdedServer(PluginLogger logger) {
        this.logger = logger;
    }

    void attach(MinecraftServer started) {
        List<Runnable> waiting;
        synchronized (this) {
            if (!(lifecycle instanceof BeforeStart beforeStart)) return;
            lifecycle = new Running(started);
            waiting = beforeStart.waiting;
        }
        for (Runnable task : waiting) started.execute(task);
    }

    void detach() {
        synchronized (this) {
            lifecycle = Stopped.INSTANCE;
            online.clear();
            delayed.clear();
        }
    }

    void tick() {
        List<Runnable> due = new ArrayList<>();
        synchronized (this) {
            currentTick++;
            while (!delayed.isEmpty() && delayed.peek().dueTick <= currentTick) due.add(delayed.poll().task);
        }
        for (Runnable task : due) runGuarded(task);
    }

    private void runGuarded(Runnable task) {
        try {
            task.run();
        } catch (RuntimeException failure) {
            logger.warning("A scheduled modl task failed", failure);
        }
    }

    void joined(ServerPlayer player) {
        online.put(player.getUUID(), player.connection);
    }

    void left(ServerPlayer player) {
        online.remove(player.getUUID(), player.connection);
    }

    public @Nullable ServerPlayer player(UUID uuid) {
        ServerGamePacketListenerImpl connection = online.get(uuid);
        return connection == null ? null : connection.player;
    }

    public @Nullable ServerPlayer player(String name) {
        for (ServerGamePacketListenerImpl connection : online.values()) {
            if (Profiles.name(connection.player.getGameProfile()).equalsIgnoreCase(name)) return connection.player;
        }
        return null;
    }

    public List<ServerPlayer> players() {
        List<ServerPlayer> players = new ArrayList<>(online.size());
        for (ServerGamePacketListenerImpl connection : online.values()) players.add(connection.player);
        return players;
    }

    public int onlineCount() {
        return online.size();
    }

    public static CommandSourceStack consoleSource(MinecraftServer server) {
        return Objects.requireNonNull(server.createCommandSourceStack(), "the server console has no command source");
    }

    public @Nullable MinecraftServer current() {
        return lifecycle instanceof Running running ? running.server() : null;
    }

    public boolean isOnMainThread() {
        MinecraftServer running = current();
        return running != null && running.isSameThread();
    }

    public void execute(Runnable task) {
        MinecraftServer running;
        synchronized (this) {
            Lifecycle current = lifecycle;
            if (current instanceof Running started) {
                running = started.server();
            } else {
                if (current instanceof BeforeStart beforeStart) beforeStart.waiting.add(task);
                return;
            }
        }
        if (running.isSameThread()) task.run();
        else running.execute(task);
    }

    public void runForPlayer(UUID uuid, Runnable task) {
        runForPlayer(uuid, task, () -> {});
    }

    public void runForPlayer(UUID uuid, Runnable task, Runnable gone) {
        execute(() -> {
            if (player(uuid) != null) task.run();
            else gone.run();
        });
    }

    public void later(Runnable task, long delayTicks) {
        long ticks = Math.max(1L, delayTicks);
        synchronized (this) {
            if (!(lifecycle instanceof Running)) return;
            delayed.add(new DelayedTask(currentTick + ticks, sequence++, task));
        }
    }

    private sealed interface Lifecycle permits BeforeStart, Running, Stopped {
    }

    private static final class BeforeStart implements Lifecycle {
        private final List<Runnable> waiting = new ArrayList<>();
    }

    private record Running(MinecraftServer server) implements Lifecycle {
    }

    private enum Stopped implements Lifecycle {
        INSTANCE
    }

    private static final class DelayedTask implements Comparable<DelayedTask> {
        private final long dueTick;
        private final long order;
        private final Runnable task;

        private DelayedTask(long dueTick, long order, Runnable task) {
            this.dueTick = dueTick;
            this.order = order;
            this.task = task;
        }

        @Override
        public int compareTo(DelayedTask other) {
            int byTick = Long.compare(dueTick, other.dueTick);
            return byTick != 0 ? byTick : Long.compare(order, other.order);
        }
    }
}
