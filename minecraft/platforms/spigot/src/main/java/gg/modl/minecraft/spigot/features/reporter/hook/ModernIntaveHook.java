package gg.modl.minecraft.spigot.features.reporter.hook;

import ac.intave.access.IntaveAccessor;
import ac.intave.access.event.EventHandler;
import ac.intave.access.event.EventPriority;
import ac.intave.access.event.IntaveViolationEvent;
import gg.modl.minecraft.features.reporter.detection.DetectionSource;
import gg.modl.minecraft.features.reporter.hook.AnticheatAttachment;
import gg.modl.minecraft.features.reporter.hook.AnticheatFlagSink;
import org.bukkit.event.Listener;

import java.util.UUID;

public final class ModernIntaveHook implements Listener, AnticheatAttachment {
    public static final String NAME = "Intave";
    private static final DetectionSource SOURCE = DetectionSource.named(NAME);

    private final AnticheatFlagSink sink;

    private ModernIntaveHook(AnticheatFlagSink sink) {
        this.sink = sink;
    }

    public static AnticheatAttachment attach(AnticheatFlagSink sink) {
        ModernIntaveHook hook = new ModernIntaveHook(sink);
        IntaveAccessor.access().ifPresent(access -> {
            access.events().register(hook);
        });
        return hook;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFlag(IntaveViolationEvent event) {
        UUID playerUuid = event.playerId();
        String playerName = event.playerAccess().name();
        String check = event.checkName();

        if (event.isCancelled()) {
            sink.skipped(SOURCE, check, playerName);
            return;
        }
        sink.flag(SOURCE, playerUuid, playerName, check, event.message());
    }

    @Override
    public void detach() {
        IntaveAccessor.access().ifPresent(access -> {
            access.events().unregister(this);
        });
    }
}
