package gg.modl.minecraft.spigot;

import gg.modl.minecraft.adventurechat.AdventureComponents;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.PublicMethods;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;

public final class SpigotDisconnects {
    private final @Nullable Method componentKick;
    private final @Nullable Method componentRefusal;

    SpigotDisconnects(@Nullable Method componentKick, @Nullable Method componentRefusal) {
        this.componentKick = componentKick;
        this.componentRefusal = componentRefusal;
    }

    public static SpigotDisconnects detect(PluginLogger logger) {
        Class<?> component = adventureComponent();
        Method kick = component == null ? null
                : PublicMethods.instanceWithParameters(Player.class, "kick", component).orElse(null);
        Method refusal = component == null ? null
                : PublicMethods.instanceWithParameters(AsyncPlayerPreLoginEvent.class, "disallow",
                        AsyncPlayerPreLoginEvent.Result.class, component).orElse(null);
        if (kick == null || refusal == null) {
            logger.debug("This server has no component kick API; kicks and login refusals use legacy text.");
        }
        return new SpigotDisconnects(kick, refusal);
    }

    public void kick(Player player, ChatText reason) {
        Method kick = componentKick;
        if (kick == null || !invoke(kick, player, AdventureComponents.of(reason))) player.kickPlayer(reason.legacyText());
    }

    public void refuse(AsyncPlayerPreLoginEvent event, ChatText reason) {
        Method refusal = componentRefusal;
        AsyncPlayerPreLoginEvent.Result result = AsyncPlayerPreLoginEvent.Result.KICK_OTHER;
        if (refusal == null || !invoke(refusal, event, result, AdventureComponents.of(reason))) {
            event.disallow(result, reason.legacyText());
        }
    }

    private static boolean invoke(Method method, Object target, Object... arguments) {
        try {
            method.invoke(target, arguments);
            return true;
        } catch (ReflectiveOperationException | RuntimeException unsupported) {
            return false;
        }
    }

    private static @Nullable Class<?> adventureComponent() {
        try {
            return Component.class;
        } catch (LinkageError missing) {
            return null;
        }
    }
}
