package gg.modl.minecraft.spigot.features;

import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.replay.recording.ReplayRecorder;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@RequiredArgsConstructor
final class SwingReads {
    private static final long NEXT_TICK = 1L;

    private final FeatureScheduler scheduler;
    private final ReplayRecorder recorder;
    private final Map<UUID, Reader> readers = new ConcurrentHashMap<>();

    void start(Player player) {
        ServerSwings.of(player).ifPresent(swings -> {
            Reader reader = new Reader(player, swings);
            readers.put(player.getUniqueId(), reader);
            reader.open();
        });
    }

    void forget(UUID uuid) {
        readers.remove(uuid);
    }

    void clear() {
        readers.clear();
    }

    @RequiredArgsConstructor
    private final class Reader {
        private final Player player;
        private final ServerSwings swings;
        private @Nullable Object last;

        private void open() {
            try {
                last = swings.current(player);
            } catch (ReflectiveOperationException | RuntimeException unreadable) {
                readers.remove(player.getUniqueId(), this);
                return;
            }
            recorder.serverSwings(player.getUniqueId(), true);
            readNextTick();
        }

        private void readNextTick() {
            scheduler.runForPlayerLater(player.getUniqueId(), this::read, NEXT_TICK);
        }

        private void read() {
            UUID uuid = player.getUniqueId();
            if (readers.get(uuid) != this) return;
            if (!recorder.isRecording(uuid)) {
                readers.remove(uuid, this);
                return;
            }
            InteractionHand started;
            try {
                started = startedHand();
            } catch (ReflectiveOperationException | RuntimeException unreadable) {
                readers.remove(uuid, this);
                recorder.serverSwings(uuid, false);
                return;
            }
            if (started != null) recorder.serverSwing(uuid, started);
            readNextTick();
        }

        private @Nullable InteractionHand startedHand() throws ReflectiveOperationException {
            Object current = swings.current(player);
            if (current == last) return null;
            last = current;
            return current == null ? null : swings.visibleHand(current);
        }
    }
}
