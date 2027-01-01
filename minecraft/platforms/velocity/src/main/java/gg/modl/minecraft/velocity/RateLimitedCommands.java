package gg.modl.minecraft.velocity;

import com.velocitypowered.api.proxy.config.ProxyConfig;
import gg.modl.minecraft.core.util.PluginLogger;

final class RateLimitedCommands {
    private RateLimitedCommands() {
    }

    static void warnIfUnseen(ProxyConfig config, PluginLogger logger) {
        if (!skipProxyPlugins(config)) return;
        logger.warning("[network] Velocity passes a player's commands that come within " + config.getCommandRatelimit()
                + " ms of each other straight to the server, so modl misses them in the command log and in the private "
                + "message rules. Set forward-commands-if-rate-limited = false in velocity.toml");
    }

    private static boolean skipProxyPlugins(ProxyConfig config) {
        try {
            return config.getCommandRatelimit() > 0 && config.isForwardCommandsIfRateLimited();
        } catch (NoSuchMethodError | AbstractMethodError olderVelocity) {
            return false;
        }
    }
}
