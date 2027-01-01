package gg.modl.minecraft.core.mute;

import gg.modl.minecraft.api.SimplePunishment;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public final class ChatMuteRoster {
    private final Object writes = new Object();
    private volatile Map<UUID, SimplePunishment> mutes = Collections.emptyMap();
    private volatile List<String> mutedCommands = Collections.emptyList();
    private final AtomicLong revision = new AtomicLong();
    private volatile Runnable changeListener = () -> { };

    public @Nullable SimplePunishment muteOf(UUID player) {
        SimplePunishment mute = mutes.get(player);
        return mute == null || mute.isExpired() ? null : mute;
    }

    public Map<UUID, SimplePunishment> mutes() {
        return mutes;
    }

    public List<String> mutedCommands() {
        return mutedCommands;
    }

    public long revision() {
        return revision.get();
    }

    public void onChange(Runnable listener) {
        changeListener = listener;
    }

    public void mute(UUID player, SimplePunishment mute) {
        synchronized (writes) {
            if (mutes.get(player) == mute) return;
            Map<UUID, SimplePunishment> next = new HashMap<>(mutes);
            next.put(player, mute);
            replaceMutes(next);
        }
        changeListener.run();
    }

    public void unmute(UUID player) {
        synchronized (writes) {
            if (!mutes.containsKey(player)) return;
            Map<UUID, SimplePunishment> next = new HashMap<>(mutes);
            next.remove(player);
            replaceMutes(next);
        }
        changeListener.run();
    }

    public void useMutedCommands(Collection<String> commands) {
        synchronized (writes) {
            replaceCommands(commands);
        }
        changeListener.run();
    }

    public void replaceAll(Map<UUID, SimplePunishment> nextMutes, Collection<String> nextCommands) {
        synchronized (writes) {
            replaceMutes(new HashMap<>(nextMutes));
            replaceCommands(nextCommands);
        }
        changeListener.run();
    }

    private void replaceMutes(Map<UUID, SimplePunishment> next) {
        mutes = Collections.unmodifiableMap(next);
        revision.incrementAndGet();
    }

    private void replaceCommands(Collection<String> next) {
        mutedCommands = Collections.unmodifiableList(new ArrayList<>(next));
        revision.incrementAndGet();
    }
}
