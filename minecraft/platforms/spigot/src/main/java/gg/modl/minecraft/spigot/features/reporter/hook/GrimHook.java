package gg.modl.minecraft.spigot.features.reporter.hook;

import ac.grim.grimac.api.GrimAbstractAPI;
import ac.grim.grimac.api.GrimUser;
import ac.grim.grimac.api.event.events.FlagEvent;
import ac.grim.grimac.api.plugin.BasicGrimPlugin;
import ac.grim.grimac.api.plugin.GrimPlugin;
import gg.modl.minecraft.features.reporter.detection.DetectionSource;
import gg.modl.minecraft.features.reporter.hook.AnticheatAttachment;
import gg.modl.minecraft.features.reporter.hook.AnticheatFlagSink;
import org.bukkit.Bukkit;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

import static gg.modl.minecraft.core.util.Java8Collections.listOf;

public final class GrimHook {
    public static final String NAME = "GrimAC";
    private static final DetectionSource SOURCE = DetectionSource.named(NAME);

    private GrimHook() {
    }

    public static @Nullable AnticheatAttachment attach(JavaPlugin plugin, AnticheatFlagSink sink) {
        RegisteredServiceProvider<GrimAbstractAPI> registration =
                Bukkit.getServicesManager().getRegistration(GrimAbstractAPI.class);
        if (registration == null) return null;
        GrimAbstractAPI grimApi = registration.getProvider();
        GrimPlugin grimPlugin = new BasicGrimPlugin(plugin.getLogger(), plugin.getDataFolder(), plugin.getName(),
                plugin.getDescription().getVersion(), listOf());
        grimApi.getEventBus().subscribe(grimPlugin, FlagEvent.class, event -> onFlag(sink, event));
        return () -> grimApi.getEventBus().unregisterAllListeners(grimPlugin);
    }

    private static void onFlag(AnticheatFlagSink sink, FlagEvent event) {
        GrimUser user = event.getPlayer();
        String check = event.getCheck().getCheckName();
        if (event.isCancelled()) {
            sink.skipped(SOURCE, check, user.getName());
            return;
        }
        sink.flag(SOURCE, user.getUniqueId(), user.getName(), check, event.getVerbose());
    }
}
