package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.freeze.FrozenPlayers;
import gg.modl.minecraft.features.mute.MutedCommandGuard;
import gg.modl.minecraft.spigot.SpigotChat;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

@RequiredArgsConstructor
public class MemberChatGuard implements Listener {
    private final JavaPlugin plugin;
    private final FeaturesLocaleManager localeManager;
    private final FrozenPlayers frozenPlayers;
    private final MutedCommandGuard mutedCommands;
    private final SpigotChat chat;

    public void register() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void unregister() {
        HandlerList.unregisterAll(this);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (frozenPlayers.isFrozen(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        ChatText refusal = frozenPlayers.isFrozen(player)
                ? localeManager.text("freeze.no_commands") : mutedCommands.refusal(player, event.getMessage());
        if (refusal == null) return;
        event.setCancelled(true);
        chat.send(event.getPlayer(), refusal);
    }
}
