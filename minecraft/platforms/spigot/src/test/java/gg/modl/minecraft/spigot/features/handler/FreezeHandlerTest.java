package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeatureTask;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.spigot.TestChats;
import gg.modl.minecraft.spigot.ReceivedChat;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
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
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.mockito.invocation.InvocationOnMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SMART_NULLS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FreezeHandlerTest {

    private final InlineScheduler scheduler = new InlineScheduler();
    private final World world = mock(World.class);
    private final UUID worldId = UUID.randomUUID();
    private final UUID frozenUuid = UUID.randomUUID();
    private final Player frozenPlayer = mock(Player.class);
    private final FreezeHandler freezeHandler =
            new FreezeHandler(mock(JavaPlugin.class), mock(FeaturesLocaleManager.class, FreezeHandlerTest::emptyText),
                    mock(PluginLogger.class), scheduler, TestChats.chat());

    private static Object emptyText(InvocationOnMock invocation) throws Throwable {
        if (invocation.getMethod().getReturnType() == ChatText.class) return ChatText.literal("");
        return RETURNS_SMART_NULLS.answer(invocation);
    }

    FreezeHandlerTest() {
        when(world.getUID()).thenReturn(worldId);
        when(frozenPlayer.getUniqueId()).thenReturn(frozenUuid);
        ReceivedChat.of(frozenPlayer);
    }

    private void freezeAndAnchorAt(double x, double y, double z) {
        scheduler.running = false;
        freezeHandler.getFreezeCore().freeze(frozenUuid);
        scheduler.running = true;
        PlayerMoveEvent anchoring = moveEvent(new Location(world, x, y, z), new Location(world, x, y, z));
        freezeHandler.onMove(anchoring);
    }

    private PlayerMoveEvent moveEvent(Location from, Location to) {
        PlayerMoveEvent event = mock(PlayerMoveEvent.class);
        when(event.getPlayer()).thenReturn(frozenPlayer);
        when(event.getFrom()).thenReturn(from);
        when(event.getTo()).thenReturn(to);
        return event;
    }

    @Test
    void frozenPlayerIsPinnedBackToTheAnchor() {
        freezeAndAnchorAt(10, 64, 10);

        PlayerMoveEvent running = moveEvent(new Location(world, 10, 64, 10), new Location(world, 15, 64, 10, 90f, 20f));
        freezeHandler.onMove(running);

        ArgumentCaptor<Location> pinned = ArgumentCaptor.forClass(Location.class);
        verify(running).setTo(pinned.capture());
        assertEquals(10.0, pinned.getValue().getX());
        assertEquals(10.0, pinned.getValue().getZ());
        assertEquals(90f, pinned.getValue().getYaw());
        assertEquals(20f, pinned.getValue().getPitch());
    }

    @Test
    void frozenPlayerIsNotPinnedWhileStillAtTheAnchor() {
        freezeAndAnchorAt(10, 64, 10);

        PlayerMoveEvent lookingAround = moveEvent(new Location(world, 10, 64, 10), new Location(world, 10, 64, 10, 45f, 0f));
        freezeHandler.onMove(lookingAround);

        verify(lookingAround, never()).setTo(any(Location.class));
    }

    @Test
    void crossWorldMovementTeleportsThePlayerBackToTheAnchor() {
        freezeAndAnchorAt(10, 64, 10);

        World nether = mock(World.class);
        when(nether.getUID()).thenReturn(UUID.randomUUID());
        when(frozenPlayer.getLocation()).thenReturn(new Location(nether, 1, 64, 1));
        PlayerMoveEvent inNether = moveEvent(new Location(nether, 1, 64, 1), new Location(nether, 2, 64, 1));

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(world);
            bukkit.when(() -> Bukkit.getPlayer(frozenUuid)).thenReturn(frozenPlayer);
            freezeHandler.onMove(inNether);
        }

        verify(inNether, never()).setTo(any(Location.class));

        ArgumentCaptor<Location> destination = ArgumentCaptor.forClass(Location.class);
        verify(frozenPlayer).teleport(destination.capture());
        assertEquals(world, destination.getValue().getWorld());
        assertEquals(10.0, destination.getValue().getX());
        assertEquals(10.0, destination.getValue().getZ());
        verify(frozenPlayer).setVelocity(new Vector(0, 0, 0));
    }

    @Test
    void freezingCapturesTheAnchorAndDismountsThePlayer() {
        when(frozenPlayer.getLocation()).thenReturn(new Location(world, 3, 65, 7));

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(frozenUuid)).thenReturn(frozenPlayer);
            freezeHandler.getFreezeCore().freeze(frozenUuid);
        }

        verify(frozenPlayer).leaveVehicle();
        verify(frozenPlayer).setVelocity(new Vector(0, 0, 0));

        PlayerMoveEvent running = moveEvent(new Location(world, 3, 65, 7), new Location(world, 9, 65, 7));
        freezeHandler.onMove(running);

        ArgumentCaptor<Location> pinned = ArgumentCaptor.forClass(Location.class);
        verify(running).setTo(pinned.capture());
        assertEquals(3.0, pinned.getValue().getX());
        assertEquals(7.0, pinned.getValue().getZ());
    }

    @Test
    void frozenPlayerCannotTeleportAwayFromTheAnchor() {
        freezeAndAnchorAt(10, 64, 10);

        PlayerTeleportEvent event = mock(PlayerTeleportEvent.class);
        when(event.getPlayer()).thenReturn(frozenPlayer);
        when(event.getTo()).thenReturn(new Location(world, 500, 70, 500));

        freezeHandler.onTeleport(event);

        verify(event).setCancelled(true);
    }

    @Test
    void teleportBackOntoTheAnchorIsAllowed() {
        freezeAndAnchorAt(10, 64, 10);

        PlayerTeleportEvent event = mock(PlayerTeleportEvent.class);
        when(event.getPlayer()).thenReturn(frozenPlayer);
        when(event.getTo()).thenReturn(new Location(world, 10, 64, 10, 12f, 3f));

        freezeHandler.onTeleport(event);

        verify(event, never()).setCancelled(true);
    }

    @Test
    void aTeleportWithoutATeleportEventIsUndoneByTheAnchorWatch() {
        freezeAndAnchorAt(10, 64, 10);
        when(frozenPlayer.getLocation()).thenReturn(new Location(world, -2500, -60, 2500, 30f, 5f));

        runAnchorWatch();

        ArgumentCaptor<Location> destination = ArgumentCaptor.forClass(Location.class);
        verify(frozenPlayer).teleport(destination.capture());
        assertEquals(world, destination.getValue().getWorld());
        assertEquals(10.0, destination.getValue().getX());
        assertEquals(64.0, destination.getValue().getY());
        assertEquals(10.0, destination.getValue().getZ());
        assertEquals(30f, destination.getValue().getYaw());
        verify(frozenPlayer).setVelocity(new Vector(0, 0, 0));
    }

    @Test
    void theAnchorWatchLeavesAPlayerAtTheAnchorAlone() {
        freezeAndAnchorAt(10, 64, 10);
        when(frozenPlayer.getLocation()).thenReturn(new Location(world, 10, 64, 10, 90f, 0f));

        runAnchorWatch();

        verify(frozenPlayer, never()).teleport(any(Location.class));
    }

    @Test
    void theAnchorWatchIgnoresUnfrozenPlayers() {
        freezeAndAnchorAt(10, 64, 10);
        scheduler.running = false;
        freezeHandler.getFreezeCore().unfreeze(frozenUuid);
        scheduler.running = true;
        when(frozenPlayer.getLocation()).thenReturn(new Location(world, 500, 64, 500));

        runAnchorWatch();

        verify(frozenPlayer, never()).teleport(any(Location.class));
    }

    @Test
    void unregisteringStopsTheAnchorWatch() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
            freezeHandler.register();
        }
        assertEquals(1, scheduler.timers.size());

        freezeHandler.unregister();

        assertTrue(scheduler.timers.isEmpty());
    }

    private void runAnchorWatch() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
            bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(world);
            bukkit.when(() -> Bukkit.getPlayer(frozenUuid)).thenReturn(frozenPlayer);
            freezeHandler.register();
            scheduler.runTimers();
        }
    }

    @Test
    void frozenPlayerCannotUsePortals() {
        freezeAndAnchorAt(10, 64, 10);

        PlayerPortalEvent event = mock(PlayerPortalEvent.class);
        when(event.getPlayer()).thenReturn(frozenPlayer);

        freezeHandler.onPortal(event);

        verify(event).setCancelled(true);
    }

    @Test
    void respawningMovesTheAnchorToTheRespawnPoint() {
        freezeAndAnchorAt(10, 64, 10);

        PlayerRespawnEvent respawn = mock(PlayerRespawnEvent.class);
        when(respawn.getPlayer()).thenReturn(frozenPlayer);
        when(respawn.getRespawnLocation()).thenReturn(new Location(world, 0, 70, 0));
        freezeHandler.onRespawn(respawn);

        PlayerMoveEvent atSpawn = moveEvent(new Location(world, 0, 70, 0), new Location(world, 0, 70, 0));
        freezeHandler.onMove(atSpawn);

        verify(atSpawn, never()).setTo(any(Location.class));
    }

    @Test
    void aDeathWithoutARespawnEventMovesTheAnchorToWhereThePlayerRespawned() {
        freezeAndAnchorAt(10, 64, 10);
        die();

        runAnchorWatch();
        freezeHandler.onMove(moveEvent(new Location(world, 10, 64, 10), new Location(world, 10, 64, 10)));
        respawnAt(0, 70, 0);
        runAnchorWatch();

        verify(frozenPlayer, never()).teleport(any(Location.class));
        assertPinnedAt(0, 70, 0);
    }

    @Test
    void aPlayerFrozenOnTheDeathScreenIsAnchoredWhereTheyRespawn() {
        when(frozenPlayer.isDead()).thenReturn(true);
        when(frozenPlayer.getLocation()).thenReturn(new Location(world, 10, 64, 10));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(frozenUuid)).thenReturn(frozenPlayer);
            freezeHandler.getFreezeCore().freeze(frozenUuid);
        }
        verify(frozenPlayer, never()).leaveVehicle();

        respawnAt(0, 70, 0);
        runAnchorWatch();

        verify(frozenPlayer, never()).teleport(any(Location.class));
        assertPinnedAt(0, 70, 0);
    }

    private void die() {
        when(frozenPlayer.isDead()).thenReturn(true);
        when(frozenPlayer.getLocation()).thenReturn(new Location(world, 10, 64, 10));
        PlayerDeathEvent death = mock(PlayerDeathEvent.class);
        when(death.getEntity()).thenReturn(frozenPlayer);
        freezeHandler.onDeath(death);
    }

    private void respawnAt(double x, double y, double z) {
        when(frozenPlayer.isDead()).thenReturn(false);
        when(frozenPlayer.getLocation()).thenReturn(new Location(world, x, y, z));
    }

    private void assertPinnedAt(double x, double y, double z) {
        PlayerMoveEvent running = moveEvent(new Location(world, x, y, z), new Location(world, x + 5, y, z));
        freezeHandler.onMove(running);

        ArgumentCaptor<Location> pinned = ArgumentCaptor.forClass(Location.class);
        verify(running).setTo(pinned.capture());
        assertEquals(x, pinned.getValue().getX());
        assertEquals(y, pinned.getValue().getY());
        assertEquals(z, pinned.getValue().getZ());
    }

    @Test
    void frozenPlayerCannotBoardAVehicle() {
        freezeAndAnchorAt(10, 64, 10);

        VehicleEnterEvent event = mock(VehicleEnterEvent.class);
        when(event.getEntered()).thenReturn(frozenPlayer);

        freezeHandler.onVehicleEnter(event);

        verify(event).setCancelled(true);
    }

    @Test
    void frozenPlayerCannotDropClickOrInteract() {
        freezeAndAnchorAt(10, 64, 10);

        PlayerDropItemEvent dropEvent = mock(PlayerDropItemEvent.class);
        when(dropEvent.getPlayer()).thenReturn(frozenPlayer);
        freezeHandler.onDropItem(dropEvent);
        verify(dropEvent).setCancelled(true);

        InventoryClickEvent clickEvent = mock(InventoryClickEvent.class);
        when(clickEvent.getWhoClicked()).thenReturn(frozenPlayer);
        freezeHandler.onInventoryClick(clickEvent);
        verify(clickEvent).setCancelled(true);

        PlayerInteractEvent interactEvent = mock(PlayerInteractEvent.class);
        when(interactEvent.getPlayer()).thenReturn(frozenPlayer);
        freezeHandler.onInteract(interactEvent);
        verify(interactEvent).setCancelled(true);

        PlayerInteractEntityEvent interactEntityEvent = mock(PlayerInteractEntityEvent.class);
        when(interactEntityEvent.getPlayer()).thenReturn(frozenPlayer);
        freezeHandler.onInteractEntity(interactEntityEvent);
        verify(interactEntityEvent).setCancelled(true);
    }

    @Test
    void unfrozenPlayerDropClickAndInteractNotCancelled() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());

        PlayerDropItemEvent dropEvent = mock(PlayerDropItemEvent.class);
        when(dropEvent.getPlayer()).thenReturn(player);
        freezeHandler.onDropItem(dropEvent);
        verify(dropEvent, never()).setCancelled(true);

        InventoryClickEvent clickEvent = mock(InventoryClickEvent.class);
        when(clickEvent.getWhoClicked()).thenReturn(player);
        freezeHandler.onInventoryClick(clickEvent);
        verify(clickEvent, never()).setCancelled(true);

        PlayerInteractEvent interactEvent = mock(PlayerInteractEvent.class);
        when(interactEvent.getPlayer()).thenReturn(player);
        freezeHandler.onInteract(interactEvent);
        verify(interactEvent, never()).setCancelled(true);
    }

    @Test
    void frozenPlayerCannotHurtAnotherPlayer() {
        freezeAndAnchorAt(10, 64, 10);

        EntityDamageByEntityEvent hit = damageEvent(frozenPlayer, mock(Player.class));
        freezeHandler.onDamageOther(hit);

        verify(hit).setCancelled(true);
    }

    @Test
    void projectilesShotByAFrozenPlayerDoNoDamage() {
        freezeAndAnchorAt(10, 64, 10);
        Arrow arrow = mock(Arrow.class);
        when(arrow.getShooter()).thenReturn(frozenPlayer);

        EntityDamageByEntityEvent hit = damageEvent(arrow, mock(Zombie.class));
        freezeHandler.onDamageOther(hit);

        verify(hit).setCancelled(true);
    }

    @Test
    void unfrozenAttackersStillDealDamage() {
        freezeAndAnchorAt(10, 64, 10);
        Player attacker = mock(Player.class);
        when(attacker.getUniqueId()).thenReturn(UUID.randomUUID());
        Arrow arrow = mock(Arrow.class);
        when(arrow.getShooter()).thenReturn(attacker);

        EntityDamageByEntityEvent direct = damageEvent(attacker, frozenPlayer);
        freezeHandler.onDamageOther(direct);
        EntityDamageByEntityEvent shot = damageEvent(arrow, frozenPlayer);
        freezeHandler.onDamageOther(shot);
        EntityDamageByEntityEvent mob = damageEvent(mock(Zombie.class), frozenPlayer);
        freezeHandler.onDamageOther(mob);

        verify(direct, never()).setCancelled(true);
        verify(shot, never()).setCancelled(true);
        verify(mob, never()).setCancelled(true);
    }

    private static EntityDamageByEntityEvent damageEvent(Entity damager, Entity victim) {
        EntityDamageByEntityEvent event = mock(EntityDamageByEntityEvent.class);
        when(event.getDamager()).thenReturn(damager);
        when(event.getEntity()).thenReturn(victim);
        return event;
    }

    @Test
    void quitReleasesTheLocalFreeze() {
        scheduler.running = false;
        freezeHandler.getFreezeCore().freeze(frozenUuid);
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(frozenPlayer);

        freezeHandler.onQuit(quit);

        assertFalse(freezeHandler.isFrozen(frozenUuid));
    }

    @Test
    void anAnchorCapturedAfterAQuickUnfreezeIsNotKept() {
        when(frozenPlayer.getLocation()).thenReturn(new Location(world, 3, 65, 7));
        scheduler.deferring = true;
        freezeHandler.getFreezeCore().freeze(frozenUuid);
        freezeHandler.getFreezeCore().unfreeze(frozenUuid);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(frozenUuid)).thenReturn(frozenPlayer);
            scheduler.runQueued();
        }

        verify(frozenPlayer, never()).leaveVehicle();

        freezeHandler.getFreezeCore().freeze(frozenUuid);
        PlayerMoveEvent elsewhere = moveEvent(new Location(world, 40, 70, 40), new Location(world, 41, 70, 40));
        freezeHandler.onMove(elsewhere);

        verify(elsewhere, never()).setTo(any(Location.class));
    }

    @Test
    void unregisteringRemovesTheFreezeListener() {
        RegisteredListeners.register(freezeHandler, PlayerMoveEvent.getHandlerList());

        freezeHandler.unregister();

        assertFalse(RegisteredListeners.isRegistered(freezeHandler, PlayerMoveEvent.getHandlerList()));
    }

    private static class InlineScheduler implements FeatureScheduler {
        private boolean running = true;
        private boolean deferring;
        private final List<Runnable> queued = new ArrayList<>();
        private final List<Runnable> timers = new ArrayList<>();

        void runQueued() {
            List<Runnable> tasks = new ArrayList<>(queued);
            queued.clear();
            tasks.forEach(Runnable::run);
        }

        @Override
        public void runOnMainThread(Runnable task) {
            if (running) task.run();
        }

        @Override
        public void runForPlayer(UUID playerUuid, Runnable task) {
            if (deferring) queued.add(task);
            else if (running) task.run();
        }

        @Override
        public void runForPlayer(UUID playerUuid, Runnable task, Runnable gone) {
            if (running) task.run();
            else gone.run();
        }

        @Override
        public void runLater(Runnable task, long delayTicks) {
        }

        @Override
        public void runAsync(Runnable task) {
        }

        @Override
        public void runForPlayerLater(UUID playerUuid, Runnable task, long delayTicks) {
        }

        @Override
        public FeatureTask runTimerAsync(Runnable task, long delay, long period, TimeUnit unit) {
            timers.add(task);
            return () -> timers.remove(task);
        }

        void runTimers() {
            new ArrayList<>(timers).forEach(Runnable::run);
        }

        @Override
        public void cancelTask(FeatureTask task) {
            task.cancel();
        }
    }
}
