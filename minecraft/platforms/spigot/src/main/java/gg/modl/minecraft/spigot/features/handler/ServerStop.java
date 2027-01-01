package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.util.PublicMethods;
import org.bukkit.Server;

import java.lang.reflect.Method;
import java.util.Optional;

final class ServerStop {
    private static final Optional<Method> IS_STOPPING =
            PublicMethods.withoutParameters(Server.class, "isStopping").stream().findFirst();

    private ServerStop() {
    }

    static boolean isKnownFor(Server server) {
        return IS_STOPPING.isPresent() && isStopping(IS_STOPPING.get(), server);
    }

    private static boolean isStopping(Method isStopping, Server server) {
        try {
            return Boolean.TRUE.equals(isStopping.invoke(server));
        } catch (ReflectiveOperationException unreadable) {
            return false;
        }
    }
}
