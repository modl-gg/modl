package gg.modl.minecraft.spigot.features.reporter.hook;

import gg.modl.minecraft.features.reporter.detection.DetectionSource;
import gg.modl.minecraft.features.reporter.hook.AnticheatAttachment;
import gg.modl.minecraft.features.reporter.hook.AnticheatFlagSink;
import me.frep.vulcan.api.event.VulcanFlagEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

public final class VulcanHook implements Listener {
    public static final String NAME = "Vulcan";
    private static final DetectionSource SOURCE = DetectionSource.named(NAME);

    private final AnticheatFlagSink sink;

    private VulcanHook(AnticheatFlagSink sink) {
        this.sink = sink;
    }

    public static AnticheatAttachment attach(JavaPlugin plugin, AnticheatFlagSink sink) {
        return ListenerAttachment.register(plugin, new VulcanHook(sink));
    }

    @EventHandler
    public void onFlag(VulcanFlagEvent event) {
        Player player = event.getPlayer();
        String check = event.getCheck().getName();
        if (event.isCancelled()) {
            sink.skipped(SOURCE, check, player.getName());
            return;
        }
        sink.flag(SOURCE, player.getUniqueId(), player.getName(), check, event.getInfo());
    }
}
