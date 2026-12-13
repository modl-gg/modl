package gg.modl.minecraft.fabric.features;

import gg.modl.minecraft.core.feature.FeatureSettings;
import gg.modl.minecraft.core.network.MemberActionSender;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.fabric.FabricMods;
import gg.modl.minecraft.fabric.FabricServer;
import gg.modl.minecraft.fabric.text.FabricText;
import gg.modl.minecraft.features.AbstractServerFeatures;
import gg.modl.minecraft.features.FeaturesReloadPresenter;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.config.StaffModeConfig;
import gg.modl.minecraft.features.freeze.FreezeCore;
import gg.modl.minecraft.features.link.CoreLink;
import gg.modl.minecraft.features.link.ProxyCommandRelay;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.moderation.FeatureModerationOps;
import gg.modl.minecraft.features.moderation.LocalModerationOps;
import gg.modl.minecraft.features.reporter.hook.AnticheatRegistry;
import gg.modl.minecraft.features.staffmode.StaffModeCore;
import gg.modl.minecraft.features.staffmode.StaffModePersistence;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public final class FabricServerFeatures extends AbstractServerFeatures {
    private static final String SCOREBOARD_OBJECTIVE_NAME = "modl_staff";
    private static final long STAFF_FOOD_REFRESH_TICKS = 20;

    private static volatile @Nullable FabricServerFeatures active;

    private final FabricFeaturesContext fabricContext;
    private final FabricServerCommands serverCommands;
    private final Visibility visibility = new Visibility();
    private final Set<UUID> silentQuits = ConcurrentHashMap.newKeySet();
    private volatile @Nullable Moderation moderation;
    private long ticks;

    public FabricServerFeatures(FabricFeaturesContext context, ServerFeaturesConfig featuresConfig, PluginLogger logger,
                                FabricServerCommands serverCommands) {
        super(context, featuresConfig, logger, new AnticheatRegistry(Collections.emptyList(), logger));
        this.fabricContext = context;
        this.serverCommands = serverCommands;
    }

    static @Nullable FabricServerFeatures active() {
        return active;
    }

    @Nullable PlayerGuards guards() {
        Moderation running = moderation;
        return running == null ? null : running.guards;
    }

    @Nullable Interactions interactions() {
        Moderation running = moderation;
        return running == null ? null : running.interactions;
    }

    boolean leftSilently(UUID uuid) {
        return silentQuits.remove(uuid);
    }

    @Override
    protected LocalModerationOps startModerationHandlers(FeaturesLocaleManager localeManager,
                                                         StaffModeConfig staffModeConfig, MemberActionSender actions,
                                                         Supplier<String> serverName, boolean coreOnAnotherServer) {
        FabricServer server = fabricContext.server();
        FabricFreeze freezeOps = new FabricFreeze(server);
        FreezeCore freeze = new FreezeCore(localeManager, freezeOps);
        Sidebar sidebar = FabricMods.isLoaded(FabricMods.PACKET_EVENTS)
                ? new PacketEventsSidebar(SCOREBOARD_OBJECTIVE_NAME) : Sidebar.NONE;
        StaffModeCore staffMode = new StaffModeCore(staffModeConfig, localeManager, pluginLogger, context.getScheduler(),
                freeze, new FabricStaffModeOps(server, pluginLogger, localeManager, visibility, sidebar),
                new FabricBelongings(server), StaffModePersistence.in(context.getDataFolder(), pluginLogger), actions,
                serverName);
        PlayerGuards guards = new PlayerGuards(freeze, staffMode, visibility);
        moderation = new Moderation(guards, new Interactions(guards, localeManager), freezeOps, localeManager,
                coreOnAnotherServer);
        staffMode.start();
        active = this;
        return new FeatureModerationOps(freeze, staffMode);
    }

    @Override
    protected void applyReplaySettings(FeatureSettings previous, FeatureSettings next) {
    }

    @Override
    protected boolean supportsReplays() {
        return false;
    }

    @Override
    protected void registerPlatformEvents() {
        for (ServerPlayer online : fabricContext.server().players()) playerJoined(online.getUUID());
    }

    @Override
    protected void registerServerCommand(FeaturesLocaleManager localeManager) {
        serverCommands.serveReloads(new FeaturesReloadPresenter(localeManager, this::reload));
    }

    @Override
    protected void registerProxyCommand(CoreLink coreLink, FeaturesLocaleManager localeManager) {
        serverCommands.serveProxyCommands(new ProxyCommandRelay(localeManager, pluginLogger, context.getScheduler(), coreLink));
    }

    @Override
    protected void onDisable() {
        if (active == this) active = null;
        serverCommands.clear();
        Moderation running = moderation;
        moderation = null;
        if (running != null) {
            running.guards.staffMode().shutdown();
            running.freezeOps.clear();
        }
        visibility.clear();
        silentQuits.clear();
        fabricContext.shutdown();
    }

    public static void joined(ServerPlayer player) {
        FabricServerFeatures features = active;
        if (features == null) return;
        Moderation running = features.moderation;
        if (running != null) {
            if (running.guards.arrivesVanished(player.getUUID())) features.keepHidden(player);
            else features.visibility.forgetHidden(player.getUUID());
            running.guards.staffMode().handlePlayerJoin(player.getUUID());
        }
        features.playerJoined(player.getUUID());
    }

    public static void left(ServerPlayer player) {
        FabricServerFeatures features = active;
        if (features == null) return;
        UUID uuid = player.getUUID();
        Moderation running = features.moderation;
        boolean leftVanished = running != null && running.guards.isVanished(uuid);
        if (running != null) {
            if (leftVanished) features.silentQuits.add(uuid);
            running.guards.staffMode().handlePlayerQuit(uuid);
            running.guards.freeze().releaseLocal(uuid);
            running.freezeOps.left(uuid);
            running.interactions.forget(uuid);
        }
        features.visibility.forgetViewer(uuid);
        if (!leftVanished) features.visibility.forgetHidden(uuid);
        features.playerLeft(uuid);
    }

    private void keepHidden(ServerPlayer arrived) {
        List<UUID> removed = Collections.singletonList(arrived.getUUID());
        for (UUID viewerUuid : visibility.viewersHiding(arrived.getUUID())) {
            ServerPlayer viewer = fabricContext.server().player(viewerUuid);
            if (viewer != null) viewer.connection.send(new ClientboundPlayerInfoRemovePacket(removed));
        }
    }

    static void respawned(ServerPlayer player) {
        FabricServerFeatures features = active;
        Moderation running = features == null ? null : features.moderation;
        if (running == null) return;
        running.guards.staffMode().handlePlayerRespawn(player.getUUID());
        running.freezeOps.respawned(player, running.guards.isFrozen(player.getUUID()));
    }

    public static boolean allowsChat(ServerPlayer player) {
        FabricServerFeatures features = active;
        Moderation running = features == null ? null : features.moderation;
        return running == null || !running.coreOnAnotherServer || !running.guards.isFrozen(player.getUUID());
    }

    public static boolean allowsCommand(ServerPlayer player) {
        FabricServerFeatures features = active;
        Moderation running = features == null ? null : features.moderation;
        if (running == null || !running.coreOnAnotherServer || !running.guards.isFrozen(player.getUUID())) return true;
        player.sendSystemMessage(FabricText.colored(running.localeManager.getMessage("freeze.no_commands")));
        return false;
    }

    public static void tick() {
        FabricServerFeatures features = active;
        if (features == null) return;
        Moderation running = features.moderation;
        if (running == null) return;
        features.ticks++;
        running.interactions.tick();
        running.freezeOps.tick(running.guards.freeze().frozenPlayers());
        if (features.ticks % STAFF_FOOD_REFRESH_TICKS == 0) features.keepStaffFed(running.guards);
    }

    private void keepStaffFed(PlayerGuards guards) {
        for (ServerPlayer player : fabricContext.server().players()) {
            if (guards.inStaffMode(player.getUUID())) player.getFoodData().setFoodLevel(20);
        }
    }

    private static final class Moderation {
        private final PlayerGuards guards;
        private final Interactions interactions;
        private final FabricFreeze freezeOps;
        private final FeaturesLocaleManager localeManager;
        private final boolean coreOnAnotherServer;

        private Moderation(PlayerGuards guards, Interactions interactions, FabricFreeze freezeOps,
                           FeaturesLocaleManager localeManager, boolean coreOnAnotherServer) {
            this.guards = guards;
            this.interactions = interactions;
            this.freezeOps = freezeOps;
            this.localeManager = localeManager;
            this.coreOnAnotherServer = coreOnAnotherServer;
        }
    }
}
