package gg.modl.minecraft.spigot.features.reporter.hook;

import de.jpx3.intave.access.check.event.IntaveViolationEvent;
import gg.modl.minecraft.features.reporter.detection.DetectionSource;
import gg.modl.minecraft.features.reporter.hook.AnticheatAttachment;
import gg.modl.minecraft.features.reporter.hook.AnticheatFlagSink;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

public final class LegacyIntaveHook implements Listener {
    public static final String NAME = "Intave";
    private static final DetectionSource SOURCE = DetectionSource.named(NAME);

    private final AnticheatFlagSink sink;

    private LegacyIntaveHook(AnticheatFlagSink sink) {
        this.sink = sink;
    }

    public static AnticheatAttachment attach(JavaPlugin plugin, AnticheatFlagSink sink) {
        return ListenerAttachment.register(plugin, new LegacyIntaveHook(sink));
    }

    @EventHandler
    public void onFlag(IntaveViolationEvent event) {
        Player player = event.player();
        String check = event.checkName();
        IntaveViolationEvent.Reaction reaction = event.reaction();
        if (reaction == IntaveViolationEvent.Reaction.IGNORE || reaction == IntaveViolationEvent.Reaction.INTERRUPT) {
            sink.skipped(SOURCE, check, player.getName());
            return;
        }
        sink.flag(SOURCE, player.getUniqueId(), player.getName(), check, event.message());
    }
}
