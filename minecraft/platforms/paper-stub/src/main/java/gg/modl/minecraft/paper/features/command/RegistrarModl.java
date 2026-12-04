package gg.modl.minecraft.paper.features.command;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeaturesReloadPresenter;
import gg.modl.minecraft.features.link.CoreLink;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.plugin.Plugin;

@SuppressWarnings("unused") // Used by reflection
public class RegistrarModl {
    public static void registerModlServer(Plugin plugin, FeaturesReloadPresenter presenter) {
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, e ->
                e.registrar().register(new ModlServerCommand(presenter).create())
        );
    }

    public static void registerProxyCmd(Plugin plugin, FeaturesLocaleManager localeManager, PluginLogger logger, FeatureScheduler scheduler, CoreLink coreLink) {
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, e ->
                e.registrar().register(new ProxyCmdCommand(localeManager, logger, scheduler, coreLink).create())
        );
    }
}