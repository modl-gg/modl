package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.core.feature.FeatureSettings;
import gg.modl.minecraft.core.network.MemberActionSender;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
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
import gg.modl.minecraft.features.mute.MutedCommandGuard;
import gg.modl.minecraft.features.reporter.hook.AnticheatRegistry;
import gg.modl.minecraft.features.staffmode.StaffModeCore;
import gg.modl.minecraft.features.staffmode.StaffModePersistence;
import gg.modl.minecraft.features.voice.VoicePlatform;
import gg.modl.minecraft.modded.adapter.ModdedLoader;
import gg.modl.minecraft.modded.adapter.ModdedServer;
import gg.modl.minecraft.modded.adapter.text.ModdedText;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class ModdedServerFeatures extends AbstractServerFeatures {
    private static final String SCOREBOARD_OBJECTIVE_NAME = "modl_staff";
    private static final long STAFF_FOOD_REFRESH_TICKS = 20;

    private static volatile @Nullable ModdedServerFeatures active;
    private static volatile Predicate<UUID> unseenAtServerStop = player -> false;

    private final ModdedFeaturesContext moddedContext;
    private final ModdedLoader loader;
    private final ModdedServerCommands serverCommands;
    private final Function<String, Collection<String>> commandNames;
    private final boolean packetEvents;
    private final Visibility visibility = new Visibility();
    private volatile @Nullable Moderation moderation;
    private long ticks;

    public ModdedServerFeatures(ModdedFeaturesContext context, ServerFeaturesConfig featuresConfig, PluginLogger logger,
                                ModdedServerCommands serverCommands, Function<String, Collection<String>> commandNames,
                                boolean packetEvents, ModdedLoader loader) {
        super(context, featuresConfig, logger, new AnticheatRegistry(Collections.emptyList(), logger));
        this.loader = loader;
        this.moddedContext = context;
        this.serverCommands = serverCommands;
        this.commandNames = commandNames;
        this.packetEvents = packetEvents;
    }

    static @Nullable ModdedServerFeatures active() {
        return active;
    }

    static boolean leavesUnseen(UUID player) {
        ModdedServerFeatures running = active;
        PlayerGuards guards = running == null ? null : running.guards();
        return guards == null ? unseenAtServerStop.test(player) : guards.staffMode().isUnseen(player);
    }

    @Nullable PlayerGuards guards() {
        Moderation running = moderation;
        return running == null ? null : running.guards;
    }

    @Nullable Interactions interactions() {
        Moderation running = moderation;
        return running == null ? null : running.interactions;
    }

    @Override
    protected LocalModerationOps startModerationHandlers(FeaturesLocaleManager localeManager,
                                                         StaffModeConfig staffModeConfig, MemberActionSender actions,
                                                         Supplier<String> serverName, @Nullable MutedCommandGuard mutedCommands) {
        ModdedServer server = moddedContext.server();
        ModdedFreeze freezeOps = new ModdedFreeze(server);
        FreezeCore freeze = new FreezeCore(localeManager, freezeOps);
        Sidebar sidebar = packetEvents
                ? new PacketEventsSidebar(SCOREBOARD_OBJECTIVE_NAME) : Sidebar.NONE;
        StaffModeCore staffMode = new StaffModeCore(staffModeConfig, localeManager, pluginLogger, context.getScheduler(),
                freeze, new ModdedStaffModeOps(server, pluginLogger, localeManager, visibility, sidebar),
                new ModdedBelongings(server), StaffModePersistence.in(context.getDataFolder(), pluginLogger), actions,
                serverName);
        PlayerGuards guards = new PlayerGuards(freeze, staffMode, visibility);
        moderation = new Moderation(guards, new Interactions(guards, localeManager), freezeOps, localeManager,
                mutedCommands);
        staffMode.start();
        active = this;
        unseenAtServerStop = player -> false;
        return new FeatureModerationOps(freeze, staffMode);
    }

    @Override
    protected Collection<String> commandNames(String label) {
        return commandNames.apply(label);
    }

    @Override
    protected void applyReplaySettings(FeatureSettings previous, FeatureSettings next) {
    }

    @Override
    protected VoicePlatform voicePlatform() {
        return new ModdedVoice(loader, moddedContext.server());
    }

    @Override
    protected boolean supportsReplays() {
        return false;
    }

    @Override
    protected long replayMemoryLimitBytes() {
        return 0L;
    }

    @Override
    protected void registerPlatformEvents() {
        for (ServerPlayer online : moddedContext.server().players()) playerJoined(online.getUUID());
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
            StaffModeCore staffMode = running.guards.staffMode();
            unseenAtServerStop = staffMode::isUnseen;
            staffMode.shutdown(true);
            running.freezeOps.clear();
        }
        visibility.clear();
        moddedContext.shutdown();
    }

    public static void joined(ServerPlayer player) {
        ModdedServerFeatures features = active;
        if (features == null) return;
        Moderation running = features.moderation;
        if (running != null) {
            running.guards.staffMode().handlePlayerJoin(player.getUUID());
        }
        features.playerJoined(player.getUUID());
    }

    public static void left(ServerPlayer player) {
        ModdedServerFeatures features = active;
        if (features == null) return;
        UUID uuid = player.getUUID();
        Moderation running = features.moderation;
        if (running != null) {
            running.guards.staffMode().handlePlayerQuit(uuid);
            running.guards.freeze().releaseLocal(uuid);
            running.freezeOps.left(uuid);
            running.interactions.forget(uuid);
        }
        features.visibility.forgetViewer(uuid);
        features.visibility.forgetHidden(uuid);
        features.playerLeft(uuid);
    }

    static void respawned(ServerPlayer player) {
        ModdedServerFeatures features = active;
        Moderation running = features == null ? null : features.moderation;
        if (running == null) return;
        running.guards.staffMode().handlePlayerRespawn(player.getUUID());
        running.freezeOps.respawned(player, running.guards.isFrozen(player.getUUID()));
    }

    public static boolean allowsChat(ServerPlayer player) {
        ModdedServerFeatures features = active;
        Moderation running = features == null ? null : features.moderation;
        return running == null || running.mutedCommands == null || !running.guards.isFrozen(player.getUUID());
    }

    public static boolean allowsCommand(ServerPlayer player, String commandLine) {
        ModdedServerFeatures features = active;
        Moderation running = features == null ? null : features.moderation;
        ChatText refusal = running == null ? null : running.commandRefusal(player.getUUID(), commandLine);
        if (refusal == null) return true;
        player.sendSystemMessage(ModdedText.colored(refusal));
        return false;
    }

    public static void tick() {
        ModdedServerFeatures features = active;
        if (features == null) return;
        Moderation running = features.moderation;
        if (running == null) return;
        features.ticks++;
        running.interactions.tick();
        running.freezeOps.tick(running.guards.freeze().frozenPlayers());
        if (features.ticks % STAFF_FOOD_REFRESH_TICKS == 0) features.keepStaffFed(running.guards);
    }

    private void keepStaffFed(PlayerGuards guards) {
        for (ServerPlayer player : moddedContext.server().players()) {
            if (guards.inStaffMode(player.getUUID())) player.getFoodData().setFoodLevel(20);
        }
    }

    private static final class Moderation {
        private final PlayerGuards guards;
        private final Interactions interactions;
        private final ModdedFreeze freezeOps;
        private final FeaturesLocaleManager localeManager;
        private final @Nullable MutedCommandGuard mutedCommands;

        private Moderation(PlayerGuards guards, Interactions interactions, ModdedFreeze freezeOps,
                           FeaturesLocaleManager localeManager, @Nullable MutedCommandGuard mutedCommands) {
            this.guards = guards;
            this.interactions = interactions;
            this.freezeOps = freezeOps;
            this.localeManager = localeManager;
            this.mutedCommands = mutedCommands;
        }

        private @Nullable ChatText commandRefusal(UUID player, String commandLine) {
            MutedCommandGuard muted = mutedCommands;
            if (muted == null) return null;
            return guards.isFrozen(player) ? localeManager.text("freeze.no_commands") : muted.refusal(player, commandLine);
        }
    }
}
