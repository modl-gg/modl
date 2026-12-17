package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.boot.LoginEntrance;
import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.login.LoginVerdict;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import net.md_5.bungee.api.connection.PendingConnection;
import net.md_5.bungee.api.event.LoginEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;
import net.md_5.bungee.event.EventPriority;
import org.jspecify.annotations.Nullable;

import java.net.InetSocketAddress;
import java.net.SocketAddress;

public final class BungeeLoginListener implements Listener {
    private final Plugin plugin;
    private final LoginEntrance entrance;
    private final PluginLogger logger;
    private final BungeeSkinResolver skins;
    private final BungeeChat chat;

    BungeeLoginListener(Plugin plugin, LoginEntrance entrance, PluginLogger logger, BungeeSkinResolver skins,
                        BungeeChat chat) {
        this.plugin = plugin;
        this.entrance = entrance;
        this.logger = logger;
        this.skins = skins;
        this.chat = chat;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onLogin(LoginEvent event) {
        if (event.isCancelled()) {
            entrance.skip(event.getConnection().getUniqueId());
            return;
        }
        event.registerIntent(plugin);
        try {
            PendingConnection connection = event.getConnection();
            LoginAttempt attempt = new LoginAttempt(connection.getUniqueId(), connection.getName(),
                    addressOf(connection.getSocketAddress()), skins.resolveTexture(connection));
            Futures.whenComplete(entrance.admit(attempt), (verdict, failure) -> settle(event, verdict, failure), logger);
        } catch (RuntimeException failure) {
            settle(event, null, failure);
        }
    }

    private void settle(LoginEvent event, @Nullable LoginVerdict verdict, @Nullable Throwable failure) {
        try {
            LoginVerdict settled = verdict;
            if (failure != null || settled == null) {
                logger.warning("The login check for " + event.getConnection().getName() + " failed", failure);
                settled = LoginVerdict.refused(entrance.refusalTextAfterFailure());
            }
            if (!settled.isAdmitted()) refuse(event, settled.refusalText());
        } finally {
            event.completeIntent(plugin);
        }
    }

    @SuppressWarnings("deprecation")
    private void refuse(LoginEvent event, ChatText refusal) {
        event.setCancelReason(chat.component(refusal));
        event.setCancelled(true);
    }

    private static String addressOf(SocketAddress socketAddress) {
        if (socketAddress instanceof InetSocketAddress) return ((InetSocketAddress) socketAddress).getAddress().getHostAddress();
        String address = socketAddress.toString();
        if (address.startsWith("/")) address = address.substring(1);
        if (address.contains(":")) address = address.substring(0, address.indexOf(":"));
        return address;
    }
}
