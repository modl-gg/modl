package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.service.ChatCommandLogService;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.util.function.Supplier;

@RequiredArgsConstructor
final class RanCommandListener implements Listener {
    private final ChatCommandLogService commandLog;
    private final Supplier<String> serverName;

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCommandRan(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        commandLog.addCommand(player.getUniqueId().toString(), player.getName(), event.getMessage(), serverName.get());
    }
}
