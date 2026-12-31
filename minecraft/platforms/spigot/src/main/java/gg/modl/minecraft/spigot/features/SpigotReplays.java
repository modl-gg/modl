package gg.modl.minecraft.spigot.features;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.potion.PotionType;
import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.minecraft.core.feature.FeatureSettings;
import gg.modl.minecraft.core.replay.ActiveRecording;
import gg.modl.minecraft.core.replay.RecordingOrigin;
import gg.modl.minecraft.core.replay.ReplayCaptureResult;
import gg.modl.minecraft.core.replay.ReplayCaptureStatus;
import gg.modl.minecraft.core.replay.ReplayMemory;
import gg.modl.minecraft.core.replay.ReplayRecordingOutcome;
import gg.modl.minecraft.core.replay.ReplayRecordingResult;
import gg.modl.minecraft.core.replay.ReplayService;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.PublicMethods;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.reporter.ModlBackendReplayUploader;
import gg.modl.replay.recording.RadiusChunks;
import gg.modl.replay.recording.RecorderSettings;
import gg.modl.replay.recording.RecordingCause;
import gg.modl.replay.recording.RecordingPlacement;
import gg.modl.replay.recording.RecordingSeed;
import gg.modl.replay.recording.RecordingStatus;
import gg.modl.replay.recording.ReplayRecorder;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

final class SpigotReplays implements ReplayService, Listener {
    private static final String CAPTURE_REASON = "capture";
    private static final long JOIN_SEED_DELAY_TICKS = 20L;
    private static final ClassValue<Optional<Method>> HARDCORE = new ClassValue<Optional<Method>>() {
        @Override
        protected Optional<Method> computeValue(Class<?> type) {
            return PublicMethods.withoutParameters(type, "isHardcore").stream().findFirst();
        }
    };
    private static final ClassValue<Optional<Method>> LEVEL_KEY = new ClassValue<Optional<Method>>() {
        @Override
        protected Optional<Method> computeValue(Class<?> type) {
            return PublicMethods.withoutParameters(type, "getKey").stream().findFirst();
        }
    };

    private volatile FeatureSettings settings;
    private final FeatureScheduler scheduler;
    private final PluginLogger logger;
    private final ReplayDelivery delivery;
    private final NearbyEntitySeeder nearby;
    private final ReplayRecorder recorder;
    private final InventoryReads<ItemStack> inventories;
    private final ArmorPoints armor = ArmorPoints.ofServer();
    private final ChunkRefreshes refreshes;
    private final SwingReads swings;

    private SpigotReplays(JavaPlugin plugin, FeatureSettings settings, FeatureScheduler scheduler, PluginLogger logger,
                          Supplier<@Nullable ModlBackendReplayUploader> uploader, String minecraftVersion, LocalReplayFiles files,
                          EvidenceShare share) {
        this.settings = settings;
        this.scheduler = scheduler;
        this.logger = logger;
        this.delivery = new ReplayDelivery(uploader, minecraftVersion, logger);
        SpigotTrackingRanges ranges = SpigotTrackingRanges.ofServer();
        this.nearby = new NearbyEntitySeeder(new PacketEventsEntityStates(ranges),
                VehicleSeats.ofServer(), logger);
        this.recorder = new ReplayRecorder(RecorderSettings.builder()
                .windowSeconds(settings.getWindowSeconds())
                .radiusBlocks(settings.getRadiusBlocks())
                .minecraftVersion(minecraftVersion)
                .dataVersion(dataVersion())
                .serverSoftware(Bukkit.getName() + " " + Bukkit.getVersion())
                .recorderVersion(plugin.getDescription().getVersion())
                .build(), share, files, plugin.getLogger());
        this.recorder.recordEveryPlayer(settings.recordsEveryPlayer());
        this.recorder.open();
        this.inventories = new InventoryReads<>(scheduler, recorder::isRecording, SpigotConversionUtil::fromBukkitItemStack,
                recorder::inventory);
        this.refreshes = new ChunkRefreshes(scheduler, recorder, ranges, ChunkRegions.ofServer(),
                () -> RadiusChunks.of(this.settings.getRadiusBlocks()), System::nanoTime);
        this.swings = new SwingReads(scheduler, recorder);
    }

    static boolean packetEventsReady() {
        try {
            Class.forName("com.github.retrooper.packetevents.PacketEvents");
        } catch (ClassNotFoundException e) {
            return false;
        }
        PacketEventsAPI<?> api = PacketEvents.getAPI();
        return api != null && api.isInitialized();
    }

    static SpigotReplays start(JavaPlugin plugin, FeatureSettings settings, FeatureScheduler scheduler, PluginLogger logger,
                               Supplier<@Nullable ModlBackendReplayUploader> uploader, String minecraftVersion,
                               LocalReplayFiles files, EvidenceShare share) {
        SpigotReplays replays = new SpigotReplays(plugin, settings, scheduler, logger, uploader, minecraftVersion, files, share);
        Bukkit.getPluginManager().registerEvents(replays, plugin);
        Bukkit.getPluginManager().registerEvents(replays.inventories, plugin);
        if (settings.recordsEveryPlayer()) replays.recordOnlinePlayers();
        return replays;
    }

    void retune(FeatureSettings next) {
        FeatureSettings previous = settings;
        settings = next;
        recorder.recordEveryPlayer(next.recordsEveryPlayer());
        if (!previous.sameRecorderLimits(next)) {
            recorder.retune(next.getWindowSeconds(), next.getRadiusBlocks(), next.memoryBudgetBytes());
        }
        if (!previous.recordsEveryPlayer() && next.recordsEveryPlayer()) recordOnlinePlayers();
    }

    void detach() {
        HandlerList.unregisterAll(this);
        HandlerList.unregisterAll(inventories);
        inventories.clear();
        refreshes.clear();
        swings.clear();
        recorder.detach();
    }

    void awaitShutdown() {
        recorder.awaitShutdown();
    }

    long memoryLimitBytes() {
        return recorder.limitBytes();
    }

    private void recordOnlinePlayers() {
        for (Player online : Bukkit.getOnlinePlayers()) {
            UUID uuid = online.getUniqueId();
            scheduler.runForPlayer(uuid, () -> startMidSession(uuid, RecordingCause.AUTO_RECORD));
        }
    }

    @Override
    public CompletableFuture<ReplayCaptureResult> captureReplayResult(UUID targetUuid, String targetName) {
        if (!recorder.isRecording(targetUuid)) return CompletableFuture.completedFuture(ReplayCaptureResult.noActiveRecording());
        if (!delivery.available()) {
            logger.warning("[replay] The replay of " + targetName + " was not captured: the replay uploader is not connected");
            return CompletableFuture.completedFuture(ReplayCaptureResult.error());
        }
        return recorder.capture(targetUuid, CAPTURE_REASON).thenCompose(capture -> delivery.deliver(capture, targetUuid, targetName));
    }

    @Override
    public ReplayCaptureStatus getReplayStatus(UUID playerUuid) {
        return recorder.isRecording(playerUuid) ? ReplayCaptureStatus.OK : ReplayCaptureStatus.NO_ACTIVE_RECORDING;
    }

    @Override
    public CompletableFuture<ReplayRecordingResult> startRecording(UUID targetUuid, String targetName) {
        return onPlayerThread(targetUuid, () -> {
            ReplayRecordingOutcome outcome = startMidSession(targetUuid, RecordingCause.STAFF);
            return ReplayRecordingResult.of(outcome, activeRecording(targetUuid), memory());
        });
    }

    @Override
    public CompletableFuture<ReplayRecordingResult> stopRecording(UUID targetUuid, String targetName) {
        return onPlayerThread(targetUuid, () -> {
            boolean released = recorder.release(targetUuid, RecordingCause.STAFF);
            ActiveRecording kept = activeRecording(targetUuid);
            if (released && kept == null) return ReplayRecordingResult.of(ReplayRecordingOutcome.OK, null, memory());
            ReplayRecordingOutcome outcome = kept == null ? ReplayRecordingOutcome.NOT_RECORDING : ReplayRecordingOutcome.NOT_STARTED_BY_STAFF;
            return ReplayRecordingResult.of(outcome, kept, memory());
        });
    }

    @Override
    public CompletableFuture<ReplayRecordingResult> recordingStatus(UUID targetUuid, String targetName) {
        return CompletableFuture.completedFuture(ReplayRecordingResult.of(ReplayRecordingOutcome.OK, activeRecording(targetUuid), memory()));
    }

    @Override
    public void recordOnSuspicion(UUID playerUuid) {
        if (!settings.startsRecordingAtFlags() || recorder.keepForFlag(playerUuid)) return;
        scheduler.runForPlayer(playerUuid, () -> startMidSession(playerUuid, RecordingCause.ANTICHEAT_FLAG));
    }

    @Override
    public void keepOutOfReplays(String chatText) {
        recorder.keepOutOfChat(chatText);
    }

    @Override
    public void onPlayerDisconnect(UUID playerUuid) {
        stopRecording(playerUuid);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        RecordingSeed seed = recorder.start(uuid, player.getName(), RecordingCause.AUTO_RECORD, placement(player));
        if (recorder.isRecording(uuid)) swings.start(player);
        if (seed == null) return;
        scheduler.runForPlayerLater(uuid, () -> {
            Player joined = Bukkit.getPlayer(uuid);
            if (joined != null) seedState(seed, joined);
        }, JOIN_SEED_DELAY_TICKS);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        stopRecording(event.getPlayer().getUniqueId());
    }

    private void stopRecording(UUID uuid) {
        recorder.stop(uuid);
        refreshes.forget(uuid);
        swings.forget(uuid);
    }

    private CompletableFuture<ReplayRecordingResult> onPlayerThread(UUID uuid, Supplier<ReplayRecordingResult> task) {
        CompletableFuture<ReplayRecordingResult> result = new CompletableFuture<>();
        try {
            scheduler.runForPlayer(uuid, () -> result.complete(changeRecording(uuid, task)),
                    () -> result.complete(ReplayRecordingResult.of(ReplayRecordingOutcome.NOT_LOCAL)));
        } catch (RuntimeException e) {
            logger.warning("[replay] Could not schedule the recording change of " + uuid + ": " + e.getMessage());
            result.complete(ReplayRecordingResult.of(ReplayRecordingOutcome.ERROR));
        }
        return result;
    }

    private ReplayRecordingResult changeRecording(UUID uuid, Supplier<ReplayRecordingResult> task) {
        try {
            return task.get();
        } catch (RuntimeException e) {
            logger.warning("[replay] Could not change the recording of " + uuid + ": " + e.getMessage());
            return ReplayRecordingResult.of(ReplayRecordingOutcome.ERROR);
        }
    }

    private @Nullable ActiveRecording activeRecording(UUID uuid) {
        return recorder.status(uuid).map(SpigotReplays::activeRecording).orElse(null);
    }

    private static ActiveRecording activeRecording(RecordingStatus status) {
        return new ActiveRecording(originOf(status.getCause()), status.getRecordingMillis());
    }

    private static RecordingOrigin originOf(RecordingCause cause) {
        switch (cause) {
            case ANTICHEAT_FLAG:
                return RecordingOrigin.ANTICHEAT_FLAG;
            case STAFF:
                return RecordingOrigin.STAFF;
            default:
                return RecordingOrigin.AUTO_RECORD;
        }
    }

    private ReplayMemory memory() {
        return new ReplayMemory(recorder.usedBytes(), recorder.limitBytes(), recorder.activeRecordings());
    }

    private ReplayRecordingOutcome startMidSession(UUID uuid, RecordingCause cause) {
        Player player = Bukkit.getPlayer(uuid);
        if (player == null || !player.isOnline()) return ReplayRecordingOutcome.NOT_LOCAL;
        RecordingSeed seed = recorder.start(uuid, player.getName(), cause, placement(player));
        if (seed == null) {
            return recorder.isRecording(uuid) ? ReplayRecordingOutcome.ALREADY_RECORDING : ReplayRecordingOutcome.NOT_AVAILABLE;
        }
        seedState(seed, player);
        seedProfile(seed, player);
        nearby.seed(seed, player, settings.getRadiusBlocks());
        refreshes.start(player);
        swings.start(player);
        return ReplayRecordingOutcome.OK;
    }

    private static RecordingPlacement placement(Player player) {
        World world = player.getWorld();
        return new RecordingPlacement(worldKey(world), levelName(world), PacketEvents.getAPI().getPlayerManager().getUser(player),
                player.getEntityId());
    }

    @SuppressWarnings("deprecation")
    private void seedState(RecordingSeed seed, Player player) {
        World world = player.getWorld();
        Location location = player.getLocation();
        seed.position(location.getX(), location.getY(), location.getZ(), location.getYaw(), location.getPitch(), player.isOnGround());
        seed.status((float) player.getHealth(), player.getFoodLevel(), player.getSaturation(), (float) player.getMaxHealth(),
                player.getLevel(), player.getExp(), player.getTotalExperience(), player.getInventory().getHeldItemSlot(),
                ReplayGameMode.of(player.getGameMode()), hardcore(world));
        seed.armor(armor.read(player));
        seed.inventory(inventories.menuSlots(player.getUniqueId(), player.getInventory()));
        seedWeather(seed, player);
        seedEffects(seed, player, SpigotConversionUtil::fromBukkitPotionEffectType);
    }

    static void seedWeather(RecordingSeed seed, Player player) {
        World world = player.getWorld();
        WeatherType personal = player.getPlayerWeather();
        boolean rain = personal == null ? world.hasStorm() : personal == WeatherType.DOWNFALL;
        boolean thunder = personal == null && rain && world.isThundering();
        seed.weather(rain ? 1f : 0f, thunder ? 1f : 0f);
    }

    static void seedEffects(RecordingSeed seed, Player player, Function<PotionEffectType, @Nullable PotionType> types) {
        for (PotionEffect effect : player.getActivePotionEffects()) {
            PotionType type = types.apply(effect.getType());
            if (type == null) continue;
            seed.effect(player.getEntityId(), type, effect.getAmplifier(), effect.getDuration(), effect.isAmbient(), effect.hasParticles());
        }
    }

    private static void seedProfile(RecordingSeed seed, Player player) {
        User user = PacketEvents.getAPI().getPlayerManager().getUser(player);
        seed.targetProfile(user == null ? null : user.getProfile(), ReplayGameMode.of(player.getGameMode()));
    }

    private static boolean hardcore(World world) {
        Optional<Method> probe = HARDCORE.get(world.getClass());
        if (!probe.isPresent()) return false;
        try {
            Object value = probe.get().invoke(world);
            return Boolean.TRUE.equals(value);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    static String levelName(World world) {
        Optional<Method> probe = LEVEL_KEY.get(world.getClass());
        if (!probe.isPresent()) return worldKey(world);
        try {
            Object key = probe.get().invoke(world);
            return key == null ? worldKey(world) : key.toString();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return worldKey(world);
        }
    }

    static String worldKey(World world) {
        switch (world.getEnvironment()) {
            case NETHER: return "minecraft:the_nether";
            case THE_END: return "minecraft:the_end";
            default: return "minecraft:overworld";
        }
    }

    @SuppressWarnings("deprecation")
    private static int dataVersion() {
        try {
            Object unsafe = Bukkit.getUnsafe();
            Optional<Method> method = PublicMethods.withoutParameters(unsafe.getClass(), "getDataVersion").stream().findFirst();
            if (!method.isPresent()) return 0;
            Object value = method.get().invoke(unsafe);
            return value instanceof Integer ? (Integer) value : 0;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
    }
}
