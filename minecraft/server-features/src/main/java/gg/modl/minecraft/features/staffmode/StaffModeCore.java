package gg.modl.minecraft.features.staffmode;

import gg.modl.minecraft.core.network.MemberAction;
import gg.modl.minecraft.core.network.MemberActionKind;
import gg.modl.minecraft.core.network.MemberActionOutcome;
import gg.modl.minecraft.core.network.MemberActionSender;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.MarkupTemplate;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeatureTask;
import gg.modl.minecraft.features.config.HotbarAction;
import gg.modl.minecraft.features.config.StaffModeConfig;
import gg.modl.minecraft.features.config.StaffModeConfig.HotbarItem;
import gg.modl.minecraft.features.config.StaffModeConfig.ScoreboardConfig;
import gg.modl.minecraft.features.freeze.FrozenPlayers;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.staffmode.custody.BelongingsPort;
import gg.modl.minecraft.features.staffmode.custody.CustodyListener;
import gg.modl.minecraft.features.staffmode.custody.CustodyNotice;
import gg.modl.minecraft.features.staffmode.custody.StaffCustody;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class StaffModeCore {
    private static final long RESPAWN_SETTLE_TICKS = 1;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("MM/dd/yyyy");

    private static final Map<HotbarAction, MemberActionKind> FORWARDED_ACTIONS = forwardedActions();
    private static final Set<MemberActionOutcome> CORE_UNREACHABLE =
            Collections.unmodifiableSet(EnumSet.of(MemberActionOutcome.NO_CORE, MemberActionOutcome.RATE_LIMITED));

    private final StaffModeConfig staffModeConfig;
    private final FeaturesLocaleManager localeManager;
    private final PluginLogger logger;
    private final FeatureScheduler scheduler;
    private final FrozenPlayers frozenPlayers;
    private final StaffModeOps ops;
    private final BelongingsPort belongings;
    private final MemberActionSender actions;
    private final Supplier<String> serverName;
    private final StartingLocationReturns startingLocations;
    private final StaffCustody custody;

    private final Set<UUID> staffModeActive = ConcurrentHashMap.newKeySet();
    private final Map<UUID, UUID> targetByStaff = new ConcurrentHashMap<>();
    private final Set<UUID> vanished = ConcurrentHashMap.newKeySet();
    private final Set<UUID> hiddenFromOthers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> scoreboardActive = ConcurrentHashMap.newKeySet();
    private final Set<UUID> unreportedRefusals = ConcurrentHashMap.newKeySet();
    private final Set<UUID> awaitingRespawn = ConcurrentHashMap.newKeySet();
    private final Map<HotbarAction, Consumer<UUID>> localActions = buildLocalActions();

    private volatile Set<UUID> vanishedOnArrival = Collections.emptySet();
    private volatile boolean hidesVanishedDeaths = true;
    private volatile Consumer<UUID> targetChanged = player -> {
    };
    private @Nullable FeatureTask timer;

    public StaffModeCore(StaffModeConfig staffModeConfig, FeaturesLocaleManager localeManager, PluginLogger logger,
                         FeatureScheduler scheduler, FrozenPlayers frozenPlayers, StaffModeOps ops,
                         BelongingsPort belongings, StaffModePersistence persistence, MemberActionSender actions,
                         Supplier<String> serverName) {
        this.staffModeConfig = staffModeConfig;
        this.localeManager = localeManager;
        this.logger = logger;
        this.scheduler = scheduler;
        this.frozenPlayers = frozenPlayers;
        this.ops = new GuardedStaffModeOps(ops, logger);
        this.belongings = belongings;
        this.actions = actions;
        this.serverName = serverName;
        this.custody = new StaffCustody(belongings, persistence.getCustody(), scheduler, logger, new CustodyEvents());
        this.startingLocations = new StartingLocationReturns(this.ops, custody::holdsBelongings, scheduler,
                persistence.getStartingLocations(), logger, System::currentTimeMillis);
    }

    public void start() {
        for (UUID uuid : ops.onlinePlayerUuids()) {
            scheduler.runForPlayer(uuid, () -> {
                if (ops.isOnline(uuid)) custody.playerFoundOnline(uuid);
            });
        }
        startingLocations.load(this::returnOnlinePlayers);
        timer = scheduler.runTimerAsync(this::tick, 1, 1, TimeUnit.SECONDS);
    }

    public void shutdown(boolean serverStopping) {
        FeatureTask running = timer;
        timer = null;
        if (running != null) running.cancel();
        startingLocations.stop();
        custody.stop();
        Set<UUID> holdingCustody = new HashSet<>(staffModeActive);
        holdingCustody.addAll(custody.playersInCustody());
        for (UUID uuid : ops.onlinePlayerUuids()) {
            if (startingLocations.isPending(uuid)) holdingCustody.add(uuid);
        }
        List<UUID> unreturned = new ArrayList<>();
        for (UUID uuid : holdingCustody) {
            if (!releaseStaffMode(uuid)) unreturned.add(uuid);
        }
        if (!unreturned.isEmpty()) {
            logger.severe("[staff-mode] Belongings could not be returned before shutdown for " + unreturned
                    + "; modl keeps them and returns them when these players join again");
        }
        if (!serverStopping) showVanishedPlayers();
        awaitingRespawn.clear();
        scoreboardActive.clear();
        staffModeActive.clear();
        for (UUID staff : new ArrayList<>(targetByStaff.keySet())) untarget(staff);
        ops.clearScoreboards();
        custody.close();
        startingLocations.close();
    }

    public boolean isInStaffMode(UUID uuid) {
        return staffModeActive.contains(uuid);
    }

    public boolean hasStaffInventory(UUID uuid) {
        return staffModeActive.contains(uuid) && custody.hasTakenBelongings(uuid);
    }

    public boolean holdsBelongings(UUID uuid) {
        return custody.holdsBelongings(uuid);
    }

    public boolean isRestricted(UUID uuid) {
        return isInStaffMode(uuid) || holdsBelongings(uuid);
    }

    public boolean locksInventory(UUID uuid) {
        return isRestricted(uuid) || frozenPlayers.isFrozen(uuid);
    }

    public boolean isVanished(UUID uuid) {
        return vanished.contains(uuid);
    }

    public boolean isUnseen(UUID uuid) {
        return vanished.contains(uuid) || hiddenFromOthers.contains(uuid);
    }

    public void hideVanishedDeaths(boolean hidden) {
        hidesVanishedDeaths = hidden;
    }

    public boolean hidesDeathMessage(UUID victim, Collection<UUID> killers, Predicate<String> named) {
        if (!hidesVanishedDeaths) return false;
        return isUnseen(victim) || killers.stream().anyMatch(this::isUnseen) || isUnseenPlayerNamed(named);
    }

    private boolean isUnseenPlayerNamed(Predicate<String> named) {
        for (UUID uuid : ops.onlinePlayerUuids()) {
            String name = isUnseen(uuid) ? ops.playerName(uuid) : null;
            if (name != null && named.test(name)) return true;
        }
        return false;
    }

    public boolean announcesAdvancements(UUID uuid) {
        return !vanished.contains(uuid) && !staffModeActive.contains(uuid);
    }

    public boolean arrivesVanished(UUID uuid) {
        return vanished.contains(uuid) || vanishedOnArrival.contains(uuid);
    }

    public void expectVanishedOnArrival(Set<UUID> players) {
        vanishedOnArrival = Collections.unmodifiableSet(new HashSet<>(players));
    }

    public @Nullable UUID targetOf(UUID staff) {
        return targetByStaff.get(staff);
    }

    public boolean isTargeted(UUID player) {
        return targetByStaff.containsValue(player);
    }

    public void listenToTargets(Consumer<UUID> listener) {
        targetChanged = listener;
    }

    private void untarget(UUID staff) {
        UUID previous = targetByStaff.remove(staff);
        if (previous != null) targetChanged.accept(previous);
    }

    public Set<UUID> sessionPlayers() {
        Set<UUID> players = new HashSet<>(staffModeActive);
        players.addAll(vanished);
        players.addAll(targetByStaff.keySet());
        players.addAll(unreportedRefusals);
        return players;
    }

    public boolean hasUnreportedRefusal(UUID uuid) {
        return unreportedRefusals.contains(uuid);
    }

    public void enterStaffMode(UUID uuid) {
        if (unreportedRefusals.contains(uuid)) {
            reportRefusal(uuid);
            return;
        }
        if (!staffModeActive.add(uuid)) return;

        scheduler.runForPlayer(uuid, () -> {
            if (ops.isOnline(uuid) && staffModeActive.contains(uuid)) custody.hold(uuid);
        });
    }

    private void setUpOrRollBack(UUID uuid) {
        try {
            ops.currentLocation(uuid).ifPresent(location -> startingLocations.remember(uuid, location));
            applyStaffModeSetup(uuid);
        } catch (RuntimeException | LinkageError failure) {
            logger.warning("[staff-mode] Could not set up staff mode for " + uuid, failure);
            abandonStaffMode(uuid);
            if (!custody.holdsBelongings(uuid)) {
                ops.sendMessage(uuid, localeManager.text("staff_mode.setup_failed"));
            }
            refuse(uuid);
        }
    }

    public void exitStaffMode(UUID uuid) {
        if (unreportedRefusals.remove(uuid) && !staffModeActive.contains(uuid)) return;
        staffModeActive.remove(uuid);
        untarget(uuid);

        if (!ops.isOnline(uuid)) {
            scoreboardActive.remove(uuid);
            return;
        }

        scheduler.runForPlayer(uuid, () -> {
            if (!ops.isOnline(uuid)) return;
            leaveStaffMode(uuid);
        });
    }

    private void abandonStaffMode(UUID uuid) {
        staffModeActive.remove(uuid);
        leaveStaffMode(uuid);
    }

    private void leaveStaffMode(UUID uuid) {
        releaseStaffMode(uuid);
        hideVanishedPlayersFrom(uuid);
    }

    public void applyVanish(UUID uuid, boolean vanish) {
        boolean changed = vanish ? vanished.add(uuid) : vanished.remove(uuid);
        if (!changed) return;

        scheduler.runForPlayer(uuid, () -> {
            if (!ops.isOnline(uuid)) return;
            refreshVisibility(uuid);
            if (hasStaffInventory(uuid)) {
                updateVanishHotbarItem(uuid, vanished.contains(uuid));
            }
        });
    }

    public void setTarget(UUID staff, UUID target) {
        UUID previous = targetByStaff.put(staff, target);
        if (target.equals(previous)) return;
        if (previous != null) targetChanged.accept(previous);
        targetChanged.accept(target);
        showTarget(staff, target);
    }

    public void clearTarget(UUID staff) {
        UUID previous = targetByStaff.remove(staff);
        if (previous == null) return;
        targetChanged.accept(previous);

        scheduler.runForPlayer(staff, () -> {
            if (!ops.isOnline(staff) || !hasStaffInventory(staff)) return;
            setupHotbar(staff, staffModeConfig.getStaffHotbar());
            refreshScoreboard(staff);
        });
    }

    private void showTarget(UUID staff, UUID target) {
        scheduler.runForPlayer(staff, () -> {
            if (!ops.isOnline(staff) || !hasStaffInventory(staff)) return;
            setupHotbar(staff, staffModeConfig.getTargetHotbar());
            refreshScoreboard(staff);
            if (ops.isOnline(target)) {
                ops.teleportToPlayer(staff, target);
            }
        });
    }

    public void handleHotbarAction(UUID staffUuid, int heldSlot) {
        if (!hasStaffInventory(staffUuid)) return;
        HotbarItem item = getActiveHotbar(staffUuid).get(heldSlot);
        if (item != null && item.getAction() != null) executeAction(staffUuid, item.getAction());
    }

    public void handleTargetSelect(UUID staffUuid, int heldSlot, UUID clickedUuid) {
        if (!hasStaffInventory(staffUuid)) return;
        HotbarItem item = getActiveHotbar(staffUuid).get(heldSlot);
        if (item != null && item.getAction() == HotbarAction.TARGET_SELECTOR) {
            forward(staffUuid, MemberAction.playerAction(MemberActionKind.SELECT_TARGET, staffUuid, clickedUuid));
        }
    }

    public void handlePlayerJoin(UUID uuid) {
        if (vanishedOnArrival.contains(uuid)) vanished.add(uuid);
        if (!hasStaffInventory(uuid)) custody.playerJoined(uuid);

        if (!staffModeActive.contains(uuid)) {
            hideVanishedPlayersFrom(uuid);
        }
        refreshVisibility(uuid);
    }

    public void handlePlayerQuit(UUID uuid) {
        unreportedRefusals.remove(uuid);
        awaitingRespawn.remove(uuid);
        staffModeActive.remove(uuid);
        removeActiveScoreboard(uuid);
        vanished.remove(uuid);
        custody.playerLeft(uuid);
        untarget(uuid);
        discardScoreboard(uuid);
    }

    public void handlePlayerDeath(UUID uuid) {
        awaitingRespawn.add(uuid);
    }

    public void handlePlayerRespawn(UUID uuid) {
        awaitingRespawn.remove(uuid);
        scheduler.runForPlayerLater(uuid, () -> resumeAfterDeath(uuid), RESPAWN_SETTLE_TICKS);
    }

    private void resumeRespawnedPlayers() {
        for (UUID uuid : awaitingRespawn) {
            scheduler.runForPlayer(uuid, () -> {
                if (belongings.isAlive(uuid) && awaitingRespawn.remove(uuid)) resumeAfterDeath(uuid);
            });
        }
    }

    private void resumeAfterDeath(UUID uuid) {
        if (!ops.isOnline(uuid)) return;
        if (hasStaffInventory(uuid)) {
            ops.setGameMode(uuid, StaffGameMode.CREATIVE);
            setupHotbar(uuid, getActiveHotbar(uuid));
        } else {
            continueAfterCustody(uuid);
        }
    }

    private void applyStaffModeSetup(UUID uuid) {
        ops.setGameMode(uuid, StaffGameMode.CREATIVE);
        showVanishedPlayersTo(uuid);

        setupHotbar(uuid, getActiveHotbar(uuid));
        createScoreboard(uuid);
    }

    private void setupHotbar(UUID uuid, Map<Integer, HotbarItem> hotbar) {
        ops.clearInventory(uuid);
        boolean isVanished = vanished.contains(uuid);

        for (Map.Entry<Integer, HotbarItem> entry : hotbar.entrySet()) {
            HotbarItem item = entry.getValue();
            boolean useToggle = item.getAction() == HotbarAction.VANISH_TOGGLE
                    && !isVanished && item.getToggleItem() != null;
            applyHotbarSlot(uuid, entry.getKey(), item, useToggle);
        }
    }

    private void updateVanishHotbarItem(UUID uuid, boolean nowVanished) {
        for (Map.Entry<Integer, HotbarItem> entry : getActiveHotbar(uuid).entrySet()) {
            if (entry.getValue().getAction() == HotbarAction.VANISH_TOGGLE) {
                boolean useToggle = !nowVanished && entry.getValue().getToggleItem() != null;
                applyHotbarSlot(uuid, entry.getKey(), entry.getValue(), useToggle);
                return;
            }
        }
    }

    private void applyHotbarSlot(UUID uuid, int slot, HotbarItem item, boolean useToggle) {
        String materialId = useToggle && item.getToggleItem() != null ? item.getToggleItem() : item.getItem();
        String name = useToggle && item.getToggleName() != null ? item.getToggleName() : item.getName();
        List<String> lore = useToggle && !item.getToggleLore().isEmpty() ? item.getToggleLore() : item.getLore();

        List<ChatText> loreLines = lore.stream().map(localeManager::markup).collect(Collectors.toList());
        ops.setHotbarSlot(uuid, slot, materialId, localeManager.markup(name), loreLines);
    }

    private Map<Integer, HotbarItem> getActiveHotbar(UUID uuid) {
        return targetByStaff.containsKey(uuid) ? staffModeConfig.getTargetHotbar() : staffModeConfig.getStaffHotbar();
    }

    private void refreshVisibility(UUID uuid) {
        boolean hidden = vanished.contains(uuid);
        if (hidden) hiddenFromOthers.add(uuid);
        else if (!ops.isConnected(uuid)) return;
        else hiddenFromOthers.remove(uuid);
        for (UUID online : ops.onlinePlayerUuids()) {
            if (online.equals(uuid)) continue;
            if (!hidden) ops.showPlayer(online, uuid);
            else if (!staffModeActive.contains(online)) ops.hidePlayer(online, uuid);
        }
    }

    private void showVanishedPlayers() {
        for (UUID uuid : new ArrayList<>(vanished)) {
            if (ops.isOnline(uuid)) unvanish(uuid);
        }
        vanished.clear();
        hiddenFromOthers.clear();
    }

    private void unvanish(UUID uuid) {
        vanished.remove(uuid);
        hiddenFromOthers.remove(uuid);
        for (UUID online : ops.onlinePlayerUuids()) {
            if (!online.equals(uuid)) {
                ops.showPlayer(online, uuid);
            }
        }
    }

    private void hideVanishedPlayersFrom(UUID viewer) {
        forEachVanishedOnItsOwnThread(viewer, vanishedUuid -> {
            if (!staffModeActive.contains(viewer)) ops.hidePlayer(viewer, vanishedUuid);
        });
    }

    private void showVanishedPlayersTo(UUID viewer) {
        forEachVanishedOnItsOwnThread(viewer, vanishedUuid -> {
            if (staffModeActive.contains(viewer)) ops.showPlayer(viewer, vanishedUuid);
        });
    }

    private void forEachVanishedOnItsOwnThread(UUID viewer, Consumer<UUID> visibilityChange) {
        for (UUID vanishedUuid : vanished) {
            if (vanishedUuid.equals(viewer) || !ops.isOnline(vanishedUuid)) continue;
            scheduler.runForPlayer(vanishedUuid, () -> {
                if (ops.isOnline(viewer) && ops.isOnline(vanishedUuid) && vanished.contains(vanishedUuid)) {
                    visibilityChange.accept(vanishedUuid);
                }
            });
        }
    }

    private @Nullable UUID resolveTarget(UUID staffUuid) {
        UUID targetUuid = targetByStaff.get(staffUuid);
        if (targetUuid == null) return null;
        return ops.isOnline(targetUuid) ? targetUuid : null;
    }

    private static Map<HotbarAction, MemberActionKind> forwardedActions() {
        Map<HotbarAction, MemberActionKind> forwarded = new EnumMap<>(HotbarAction.class);
        forwarded.put(HotbarAction.VANISH_TOGGLE, MemberActionKind.TOGGLE_VANISH);
        forwarded.put(HotbarAction.STAFF_MENU, MemberActionKind.OPEN_STAFF_MENU);
        forwarded.put(HotbarAction.FREEZE_TARGET, MemberActionKind.TOGGLE_FREEZE_TARGET);
        forwarded.put(HotbarAction.STOP_TARGET, MemberActionKind.CLEAR_TARGET);
        forwarded.put(HotbarAction.INSPECT_TARGET, MemberActionKind.INSPECT_TARGET);
        forwarded.put(HotbarAction.HACKREPORT_TARGET, MemberActionKind.HACKREPORT_TARGET);
        return Collections.unmodifiableMap(forwarded);
    }

    private Map<HotbarAction, Consumer<UUID>> buildLocalActions() {
        Map<HotbarAction, Consumer<UUID>> handlers = new EnumMap<>(HotbarAction.class);
        handlers.put(HotbarAction.RANDOM_TELEPORT, this::handleRandomTeleport);
        handlers.put(HotbarAction.OPEN_INVENTORY, this::handleOpenInventory);
        handlers.put(HotbarAction.TELEPORT_TO_TARGET, this::handleTeleportToTarget);
        return handlers;
    }

    private void executeAction(UUID uuid, HotbarAction action) {
        MemberActionKind forwarded = FORWARDED_ACTIONS.get(action);
        if (forwarded != null) {
            forward(uuid, MemberAction.playerAction(forwarded, uuid, null));
            return;
        }
        Consumer<UUID> handler = localActions.get(action);
        if (handler != null) {
            handler.accept(uuid);
        }
    }

    private void refuse(UUID uuid) {
        unreportedRefusals.add(uuid);
        reportRefusal(uuid);
    }

    private void reportRefusal(UUID uuid) {
        actions.send(MemberAction.playerAction(MemberActionKind.STAFF_MODE_REFUSED, uuid, null), outcome -> {
            if (outcome == MemberActionOutcome.ACCEPTED || outcome == MemberActionOutcome.INVALID) {
                unreportedRefusals.remove(uuid);
            }
        });
    }

    private void forward(UUID actor, MemberAction action) {
        actions.send(action, outcome -> {
            if (CORE_UNREACHABLE.contains(outcome)) {
                scheduler.runForPlayer(actor, () -> ops.sendMessage(actor, localeManager.text("network.unavailable")));
            }
        });
    }

    private void handleRandomTeleport(UUID uuid) {
        List<UUID> candidates = new ArrayList<>();
        for (UUID online : ops.onlinePlayerUuids()) {
            if (!online.equals(uuid) && !staffModeActive.contains(online)) {
                candidates.add(online);
            }
        }

        if (candidates.isEmpty()) {
            ops.sendMessage(uuid, localeManager.text("staff_mode.random_teleport.no_players"));
            return;
        }

        UUID target = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        ops.teleportToPlayer(uuid, target);
        ops.sendMessage(uuid, localeManager.text("staff_mode.random_teleport.teleported",
                mapOf("player", displayName(target))));
    }

    private void handleOpenInventory(UUID uuid) {
        UUID target = resolveTarget(uuid);
        if (target != null) {
            ops.openTargetInventory(uuid, target);
        }
    }

    private void handleTeleportToTarget(UUID uuid) {
        UUID target = resolveTarget(uuid);
        if (target != null) {
            ops.teleportToPlayer(uuid, target);
            ops.sendMessage(uuid, localeManager.text("staff_mode.teleport.teleported",
                    mapOf("player", displayName(target))));
        } else {
            ops.sendMessage(uuid, localeManager.text("staff_mode.teleport.target_offline"));
        }
    }

    private void returnOnlinePlayers() {
        for (UUID uuid : ops.onlinePlayerUuids()) {
            if (startingLocations.isPending(uuid)) scheduleReturn(uuid);
        }
    }

    private void continueAfterCustody(UUID uuid) {
        if (staffModeActive.contains(uuid)) {
            custody.hold(uuid);
        } else if (custody.release(uuid) && startingLocations.isPending(uuid)) {
            startingLocations.returnPlayer(uuid);
        }
    }

    private void scheduleReturn(UUID uuid) {
        scheduler.runForPlayer(uuid, () -> {
            if (ops.isOnline(uuid) && !staffModeActive.contains(uuid)) returnCustody(uuid);
        });
    }

    private boolean releaseStaffMode(UUID uuid) {
        removeActiveScoreboard(uuid);
        return returnCustody(uuid);
    }

    private void removeActiveScoreboard(UUID uuid) {
        if (scoreboardActive.remove(uuid)) ops.removeScoreboard(uuid);
    }

    private boolean returnCustody(UUID uuid) {
        if (!custody.release(uuid)) return false;
        startingLocations.returnPlayer(uuid);
        return true;
    }

    private void createScoreboard(UUID uuid) {
        ScoreboardConfig config = getScoreboardConfig(uuid);
        if (!config.isEnabled()) return;
        scoreboardActive.add(uuid);
        ops.createScoreboard(uuid, buildContent(uuid, config));
    }

    private void removeScoreboard(UUID uuid) {
        scoreboardActive.remove(uuid);
        ops.removeScoreboard(uuid);
    }

    private void refreshScoreboard(UUID uuid) {
        removeScoreboard(uuid);
        createScoreboard(uuid);
    }

    private void discardScoreboard(UUID uuid) {
        scoreboardActive.remove(uuid);
        ops.discardScoreboard(uuid);
    }

    private void tick() {
        try {
            resumeRespawnedPlayers();
            reconcileScoreboards();
        } catch (RuntimeException | LinkageError e) {
            logger.warning("[staff-mode] The check of the players in staff mode failed", e);
        }
    }

    private void reconcileScoreboards() {
        Set<UUID> players = new HashSet<>(staffModeActive);
        players.addAll(scoreboardActive);
        for (UUID uuid : players) {
            if (!ops.isOnline(uuid)) {
                if (scoreboardActive.contains(uuid)) discardScoreboard(uuid);
                continue;
            }
            scheduler.runForPlayer(uuid, () -> reconcileScoreboard(uuid));
        }
    }

    private void reconcileScoreboard(UUID uuid) {
        if (!ops.isOnline(uuid)) {
            discardScoreboard(uuid);
            return;
        }
        ScoreboardConfig config = getScoreboardConfig(uuid);
        if (!hasStaffInventory(uuid) || !config.isEnabled()) {
            removeActiveScoreboard(uuid);
        } else if (scoreboardActive.contains(uuid)) {
            ops.updateScoreboard(uuid, buildContent(uuid, config));
        } else {
            createScoreboard(uuid);
        }
    }

    private ScoreboardContent buildContent(UUID uuid, ScoreboardConfig config) {
        Map<String, Object> values = scoreboardValues(uuid, config);
        List<MarkupTemplate> configLines = config.getLines();
        List<ScoreboardContent.Line> lines = new ArrayList<>();
        int score = configLines.size();
        for (MarkupTemplate line : configLines) lines.add(new ScoreboardContent.Line(line.render(values), score--));
        return new ScoreboardContent(config.getTitle().render(values), lines);
    }

    private Map<String, Object> scoreboardValues(UUID uuid, ScoreboardConfig config) {
        boolean isVanished = vanished.contains(uuid);
        Map<String, Object> values = new HashMap<>();
        values.put("player_name", displayName(uuid));
        values.put("server", serverName.get());
        values.put("online", String.valueOf(ops.onlinePlayerCount()));
        values.put("max_players", String.valueOf(ops.maxPlayerCount()));
        values.put("date", LocalDate.now(ZoneId.systemDefault()).format(DATE_FORMAT));
        values.put("vanish", isVanished ? config.getVanish() : ChatText.empty());
        values.put("vanish_status", scoreboardWord(isVanished ? "vanish_on" : "vanish_off"));
        values.put("vanished", scoreboardWord(isVanished ? "vanished" : "visible"));
        values.put("staff_online", String.valueOf(staffModeActive.size()));
        putTargetValues(values, uuid);
        return values;
    }

    private void putTargetValues(Map<String, Object> values, UUID staffUuid) {
        UUID targetUuid = targetByStaff.get(staffUuid);
        if (targetUuid != null && ops.isOnline(targetUuid)) {
            values.put("target_name", displayName(targetUuid));
            values.put("target_health", String.format("%.1f", ops.playerHealth(targetUuid)));
            values.put("target_ping", String.valueOf(ops.playerPing(targetUuid)));
            values.put("freeze_status", scoreboardWord(frozenPlayers.isFrozen(targetUuid) ? "frozen_yes" : "frozen_no"));
            return;
        }
        ChatText notAvailable = scoreboardWord("not_available");
        values.put("target_name", scoreboardWord(targetUuid != null ? "target_offline" : "no_target"));
        values.put("target_health", notAvailable);
        values.put("target_ping", notAvailable);
        values.put("freeze_status", notAvailable);
    }

    private ChatText scoreboardWord(String key) {
        return localeManager.text("staff_mode.scoreboard." + key);
    }

    private Object displayName(UUID uuid) {
        String playerName = ops.playerName(uuid);
        return playerName != null ? playerName : localeManager.text("staff_mode.unknown_player");
    }

    private ScoreboardConfig getScoreboardConfig(UUID uuid) {
        return targetByStaff.containsKey(uuid) ? staffModeConfig.getTargetScoreboard() : staffModeConfig.getStaffScoreboard();
    }

    private final class CustodyEvents implements CustodyListener {
        @Override
        public void custodyResolved(UUID player) {
            continueAfterCustody(player);
        }

        @Override
        public void belongingsTaken(UUID player) {
            if (!staffModeActive.contains(player)) {
                returnCustody(player);
                return;
            }
            setUpOrRollBack(player);
            UUID target = targetByStaff.get(player);
            if (target != null) showTarget(player, target);
        }

        @Override
        public void staffModeRefused(UUID player, CustodyNotice notice) {
            abandonStaffMode(player);
            notifyPlayer(player, notice);
            refuse(player);
        }

        @Override
        public void notifyPlayer(UUID player, CustodyNotice notice) {
            ops.sendMessage(player, localeManager.text(notice.localeKey()));
        }
    }
}
