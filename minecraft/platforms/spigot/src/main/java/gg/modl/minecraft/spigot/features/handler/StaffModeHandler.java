package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.config.StaffModeConfig;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.staffmode.StaffModeCore;
import gg.modl.minecraft.features.staffmode.StaffModePersistence;
import gg.modl.minecraft.core.network.MemberActionSender;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.spigot.SpigotChat;
import gg.modl.minecraft.spigot.features.folia.AsyncTeleporter;
import gg.modl.minecraft.spigot.features.handler.belongings.SpigotBelongings;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.Cancellable;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;
import java.util.function.Supplier;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class StaffModeHandler implements Listener {
    private final JavaPlugin plugin;
    private final FeaturesLocaleManager localeManager;
    private final PluginLogger pluginLogger;
    private final StaffModeCore core;
    private final InteractionHand interactionHand;
    private final SilentContainerGuard silentContainerGuard = new SilentContainerGuard();
    private final RestrictedPlayerGuard restrictedPlayerGuard;

    public StaffModeHandler(JavaPlugin plugin, FreezeHandler freezeHandler, FeaturesLocaleManager localeManager,
                            PluginLogger pluginLogger, StaffModeConfig staffModeConfig, FeatureScheduler scheduler,
                            MemberActionSender actions, Supplier<String> serverName, SpigotChat chat) {
        this(plugin, localeManager, pluginLogger, new StaffModeCore(staffModeConfig, localeManager, pluginLogger, scheduler,
                freezeHandler.getFreezeCore(),
                new SpigotStaffModeOps(plugin.getLogger(), new AsyncTeleporter(pluginLogger), scheduler, localeManager, chat),
                new SpigotBelongings(plugin), StaffModePersistence.in(plugin.getDataFolder().toPath(), pluginLogger),
                actions, serverName), InteractionHand.of(PlayerInteractEntityEvent.class));
    }

    StaffModeHandler(JavaPlugin plugin, FeaturesLocaleManager localeManager, PluginLogger pluginLogger,
                     StaffModeCore core, InteractionHand interactionHand) {
        this.plugin = plugin;
        this.localeManager = localeManager;
        this.pluginLogger = pluginLogger;
        this.core = core;
        this.interactionHand = interactionHand;
        this.restrictedPlayerGuard = new RestrictedPlayerGuard(core::locksInventory);
    }

    public void register() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(silentContainerGuard, plugin);
        Bukkit.getPluginManager().registerEvents(restrictedPlayerGuard, plugin);
        AdvancementAnnouncements.detect(core::announcesAdvancements, pluginLogger)
                .ifPresent(announcements -> announcements.registerWith(plugin, this));
        HandSwapGuard.detect(core::locksInventory).ifPresent(guard -> guard.registerWith(plugin, this));
        core.start();
    }

    public void shutdown() {
        HandlerList.unregisterAll(this);
        HandlerList.unregisterAll(silentContainerGuard);
        HandlerList.unregisterAll(restrictedPlayerGuard);
        core.shutdown(ServerStop.isKnownFor(plugin.getServer()));
    }

    public StaffModeCore getCore() {
        return core;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (event.getAction() == Action.PHYSICAL) {
            if (core.isVanished(uuid)) {
                event.setCancelled(true);
            }
            return;
        }

        if (!core.isInStaffMode(uuid)) {
            if (core.holdsBelongings(uuid)) event.setCancelled(true);
            return;
        }

        ItemStack item = event.getItem();
        if (item != null && item.hasItemMeta()) {
            event.setCancelled(true);
            if (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK) {
                core.handleHotbarAction(uuid, player.getInventory().getHeldItemSlot());
            }
            return;
        }

        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && core.isVanished(uuid) && core.hasStaffInventory(uuid)) {
            Block block = event.getClickedBlock();
            if (block != null && block.getState() instanceof InventoryHolder) {
                InventoryHolder holder = (InventoryHolder) block.getState();
                event.setCancelled(true);
                Inventory copy = SilentContainer.create(holder.getInventory().getSize(),
                        localeManager.text("staff_mode.silent_container.block_title",
                                mapOf("container", ContainerNames.of(block.getType()))));
                copy.setContents(holder.getInventory().getContents());
                player.openInventory(copy);
                return;
            }
        }

        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (!core.isInStaffMode(uuid)) {
            if (core.holdsBelongings(uuid)) event.setCancelled(true);
            return;
        }
        event.setCancelled(true);

        if (event.getRightClicked() instanceof Player && interactionHand.isMain(event)) {
            Player clicked = (Player) event.getRightClicked();
            core.handleTargetSelect(uuid, player.getInventory().getHeldItemSlot(), clicked.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockBreak(BlockBreakEvent event) {
        cancelIfRestricted(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockPlace(BlockPlaceEvent event) {
        cancelIfRestricted(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player) {
            Player player = (Player) event.getEntity();
            if (core.isInStaffMode(player.getUniqueId())) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamageOther(EntityDamageByEntityEvent event) {
        Player attacker = DamagingPlayer.of(event.getDamager());
        if (attacker != null && core.isInStaffMode(attacker.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.HIGH)
    public void onPickup(PlayerPickupItemEvent event) {
        if (isRestricted(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent event) {
        if (core.holdsBelongings(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        UUID uuid = event.getEntity().getUniqueId();
        core.handlePlayerDeath(uuid);
        if (!core.holdsBelongings(uuid)) return;
        event.getDrops().clear();
        event.setDroppedExp(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void silenceVanishedDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        if (core.hidesDeathMessage(victim.getUniqueId(), DeathInvolvement.killersOf(victim), DeathMessageNames.of(event))) {
            event.setDeathMessage(null);
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        core.handlePlayerRespawn(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onFoodChange(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player) {
            Player player = (Player) event.getEntity();
            if (core.isInStaffMode(player.getUniqueId())) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player) cancelIfRestricted((Player) event.getWhoClicked(), event);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityTarget(EntityTargetLivingEntityEvent event) {
        if (event.getTarget() instanceof Player) {
            Player player = (Player) event.getTarget();
            if (core.isVanished(player.getUniqueId())) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        core.handlePlayerJoin(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void silenceVanishedJoin(PlayerJoinEvent event) {
        if (core.isVanished(event.getPlayer().getUniqueId())) event.setJoinMessage(null);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (core.isUnseen(uuid)) event.setQuitMessage(null);
        core.handlePlayerQuit(uuid);
    }

    private boolean isRestricted(Player player) {
        return core.isRestricted(player.getUniqueId());
    }

    private void cancelIfRestricted(Player player, Cancellable event) {
        if (isRestricted(player)) {
            event.setCancelled(true);
        }
    }
}
