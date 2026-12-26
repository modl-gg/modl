package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeatureTask;
import gg.modl.minecraft.features.freeze.FreezeCore;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.spigot.SpigotChat;
import gg.modl.minecraft.spigot.features.folia.AsyncTeleporter;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class FreezeHandler implements Listener {
    static final long ANCHOR_CHECK_MILLIS = 250;

    private final JavaPlugin plugin;
    private final FeatureScheduler scheduler;
    private final SpigotFreezeOps ops;
    private final FreezeCore freezeCore;
    private volatile @Nullable FeatureTask anchorWatch;

    public FreezeHandler(JavaPlugin plugin, FeaturesLocaleManager localeManager, PluginLogger pluginLogger,
                         FeatureScheduler scheduler, SpigotChat chat) {
        this.plugin = plugin;
        this.scheduler = scheduler;
        this.ops = new SpigotFreezeOps(scheduler, new AsyncTeleporter(pluginLogger), pluginLogger, this::isFrozen, chat);
        this.freezeCore = new FreezeCore(localeManager, ops);
    }

    public void register() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        anchorWatch = scheduler.runTimerAsync(this::keepPlayersAtTheirAnchor,
                ANCHOR_CHECK_MILLIS, ANCHOR_CHECK_MILLIS, TimeUnit.MILLISECONDS);
    }

    public void unregister() {
        HandlerList.unregisterAll(this);
        FeatureTask watch = anchorWatch;
        anchorWatch = null;
        if (watch != null) scheduler.cancelTask(watch);
    }

    private void keepPlayersAtTheirAnchor() {
        for (UUID uuid : freezeCore.frozenPlayers()) {
            ops.keepAtAnchor(uuid);
        }
    }

    public boolean isFrozen(UUID uuid) {
        return freezeCore.isFrozen(uuid);
    }

    public FreezeCore getFreezeCore() {
        return freezeCore;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        freezeCore.releaseLocal(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onMove(PlayerMoveEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (!isFrozen(uuid)) return;

        Location to = event.getTo();
        if (to == null) return;

        FreezeAnchor anchor = ops.anchor(uuid);
        if (anchor == null) {
            if (!event.getPlayer().isDead()) ops.captureAnchor(uuid, event.getFrom());
            return;
        }

        if (!anchor.inWorldOf(to)) {
            ops.returnToAnchor(uuid);
            return;
        }

        if (!anchor.holds(to)) {
            event.setTo(anchor.toLocation(to.getWorld(), to.getYaw(), to.getPitch()));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTeleport(PlayerTeleportEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (!isFrozen(uuid)) return;

        FreezeAnchor anchor = ops.anchor(uuid);
        Location to = event.getTo();
        if (anchor == null || to == null || !anchor.holds(to)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPortal(PlayerPortalEvent event) {
        cancelIfFrozen(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        ops.forgetAnchor(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (!isFrozen(uuid)) return;
        ops.captureAnchor(uuid, event.getRespawnLocation());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onVehicleEnter(VehicleEnterEvent event) {
        if (event.getEntered() instanceof Player) {
            cancelIfFrozen(event, (Player) event.getEntered());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockBreak(BlockBreakEvent event) {
        cancelIfFrozen(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockPlace(BlockPlaceEvent event) {
        cancelIfFrozen(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDropItem(PlayerDropItemEvent event) {
        cancelIfFrozen(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player) {
            cancelIfFrozen(event, (Player) event.getWhoClicked());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        cancelIfFrozen(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        cancelIfFrozen(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamageOther(EntityDamageByEntityEvent event) {
        Player attacker = DamagingPlayer.of(event.getDamager());
        if (attacker != null) {
            cancelIfFrozen(event, attacker);
        }
    }

    private boolean cancelIfFrozen(Cancellable event, Player player) {
        if (!isFrozen(player.getUniqueId())) return false;
        event.setCancelled(true);
        return true;
    }
}
