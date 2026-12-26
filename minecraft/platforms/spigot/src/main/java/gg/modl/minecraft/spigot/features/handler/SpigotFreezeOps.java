package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.freeze.FreezeOps;
import gg.modl.minecraft.spigot.SpigotChat;
import gg.modl.minecraft.spigot.features.folia.AsyncTeleporter;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

@RequiredArgsConstructor
class SpigotFreezeOps implements FreezeOps {
    private final FeatureScheduler scheduler;
    private final AsyncTeleporter teleporter;
    private final PluginLogger logger;
    private final Predicate<UUID> frozen;
    private final SpigotChat chat;
    private final Map<UUID, FreezeAnchor> anchors = new ConcurrentHashMap<>();
    private final Set<UUID> returning = ConcurrentHashMap.newKeySet();

    @Override
    public void sendMessage(UUID uuid, ChatText message) {
        scheduler.runForPlayer(uuid, () -> {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) chat.send(player, message);
        });
    }

    @Override
    public void onFrozen(UUID target) {
        anchors.remove(target);
        scheduler.runForPlayer(target, () -> {
            if (!frozen.test(target)) return;
            Player player = Bukkit.getPlayer(target);
            if (player == null || player.isDead()) return;
            player.leaveVehicle();
            player.setVelocity(new Vector(0, 0, 0));
            captureAnchor(target, player.getLocation());
        });
    }

    @Override
    public void onUnfrozen(UUID target) {
        anchors.remove(target);
        returning.remove(target);
    }

    @Nullable FreezeAnchor anchor(UUID uuid) {
        return anchors.get(uuid);
    }

    void captureAnchor(UUID uuid, Location location) {
        if (location.getWorld() == null) return;
        anchors.put(uuid, FreezeAnchor.of(location));
    }

    void forgetAnchor(UUID uuid) {
        anchors.remove(uuid);
    }

    void returnToAnchor(UUID uuid) {
        if (anchors.get(uuid) == null || !returning.add(uuid)) return;
        scheduler.runForPlayer(uuid, () -> startReturn(uuid), () -> returning.remove(uuid));
    }

    void keepAtAnchor(UUID uuid) {
        scheduler.runForPlayer(uuid, () -> {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || player.isDead() || !frozen.test(uuid)) return;
            FreezeAnchor anchor = anchors.get(uuid);
            if (anchor == null) captureAnchor(uuid, player.getLocation());
            else if (!anchor.holds(player.getLocation()) && returning.add(uuid)) startReturn(uuid);
        });
    }

    private void startReturn(UUID uuid) {
        if (!teleportToAnchor(uuid)) returning.remove(uuid);
    }

    private boolean teleportToAnchor(UUID uuid) {
        FreezeAnchor anchor = anchors.get(uuid);
        Player player = Bukkit.getPlayer(uuid);
        if (anchor == null || player == null) return false;

        World world = Bukkit.getWorld(anchor.getWorldId());
        if (world == null) return false;

        Location current = player.getLocation();
        player.setVelocity(new Vector(0, 0, 0));
        Futures.whenComplete(teleporter.attempt(player, anchor.toLocation(world, current.getYaw(), current.getPitch())),
                (outcome, failure) -> returning.remove(uuid), logger);
        return true;
    }
}
