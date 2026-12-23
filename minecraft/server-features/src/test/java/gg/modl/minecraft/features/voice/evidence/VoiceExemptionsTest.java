package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.api.http.VoiceApi;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.response.VoiceExemptionStatus;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeaturePlayer;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeatureTask;
import gg.modl.voice.format.VoiceCaptureLimits;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceExemptionsTest {
    private static final UUID STAFF = new UUID(0L, 1L);
    private static final UUID FLAGGED = new UUID(0L, 2L);
    private static final UUID PLAYER = new UUID(0L, 3L);
    private static final UUID ARRIVING = new UUID(0L, 4L);

    private final Map<UUID, Boolean> decided = new HashMap<>();
    private final List<Collection<UUID>> queries = new ArrayList<>();
    private Set<UUID> exempt = Collections.singleton(FLAGGED);
    private Set<UUID> unplaced = Collections.emptySet();
    private boolean answering = true;

    @Test
    void aPermissionOrTheBackendFlagExemptsAndEveryoneElseIsBuffered() {
        exemptions().check(Arrays.asList(STAFF, FLAGGED, PLAYER));

        assertEquals(true, decided.get(STAFF));
        assertEquals(true, decided.get(FLAGGED));
        assertEquals(false, decided.get(PLAYER));
    }

    @Test
    void aPlayerTheBackendCannotPlaceYetStaysUnknownUntilItCan() {
        unplaced = Collections.singleton(ARRIVING);
        VoiceExemptions exemptions = exemptions();

        exemptions.check(Arrays.asList(PLAYER, ARRIVING));

        assertFalse(decided.containsKey(ARRIVING));
        assertEquals(false, decided.get(PLAYER));

        unplaced = Collections.emptySet();
        exemptions.check(Collections.singletonList(ARRIVING));
        assertEquals(false, decided.get(ARRIVING));
    }

    @Test
    void withoutAnAnswerOnlyPermissionHoldersAreDecided() {
        answering = false;

        exemptions().check(Arrays.asList(STAFF, PLAYER));

        assertEquals(true, decided.get(STAFF));
        assertFalse(decided.containsKey(PLAYER));
    }

    @Test
    void largeServersAreAskedInBoundedBatches() {
        List<UUID> online = new ArrayList<>();
        for (int index = 0; index < VoiceCaptureLimits.EXEMPTION_QUERY_PLAYERS + 1; index++) online.add(new UUID(1L, index));

        exemptions().check(online);

        assertEquals(2, queries.size());
        assertTrue(queries.get(0).size() <= VoiceCaptureLimits.EXEMPTION_QUERY_PLAYERS);
        assertEquals(online.size(), decided.size());
    }

    @Test
    void playersWhoJoinTogetherAreAskedInOneQueryOnTheNextCheck() {
        Set<UUID> online = new HashSet<>(Arrays.asList(PLAYER, ARRIVING, FLAGGED));
        VoiceExemptions exemptions = new VoiceExemptions(new ImmediateScheduler(), new OnlinePlayers(online), STAFF::equals,
                () -> api(), decided::put, PluginLogger.fromJul(Logger.getLogger("modl-test")));

        exemptions.playerJoined(PLAYER);
        exemptions.playerJoined(ARRIVING);
        exemptions.playerJoined(FLAGGED);
        exemptions.playerJoined(STAFF);
        assertTrue(queries.isEmpty());

        exemptions.checkPending();

        assertEquals(1, queries.size());
        assertEquals(online, new HashSet<>(queries.get(0)));
        assertEquals(false, decided.get(PLAYER));
        assertEquals(true, decided.get(FLAGGED));
        assertFalse(decided.containsKey(STAFF));

        exemptions.checkPending();
        assertEquals(1, queries.size());
    }

    private VoiceExemptions exemptions() {
        return new VoiceExemptions(null, null, STAFF::equals, () -> api(), decided::put,
                PluginLogger.fromJul(Logger.getLogger("modl-test")));
    }

    private static final class ImmediateScheduler implements FeatureScheduler {
        @Override
        public void runOnMainThread(Runnable task) {
            task.run();
        }

        @Override
        public void runForPlayer(UUID player, Runnable task) {
            task.run();
        }

        @Override
        public void runForPlayer(UUID playerUuid, Runnable task, Runnable gone) {
            task.run();
        }

        @Override
        public void runLater(Runnable task, long delayTicks) {
            task.run();
        }

        @Override
        public void runAsync(Runnable task) {
            task.run();
        }

        @Override
        public void runForPlayerLater(UUID playerUuid, Runnable task, long delayTicks) {
            task.run();
        }

        @Override
        public FeatureTask runTimerAsync(Runnable task, long delay, long period, TimeUnit unit) {
            return () -> {
            };
        }

        @Override
        public void cancelTask(FeatureTask task) {
        }
    }

    private static final class OnlinePlayers implements FeaturePlayerProvider {
        private final Set<UUID> online;

        private OnlinePlayers(Set<UUID> online) {
            this.online = online;
        }

        @Override
        public Collection<FeaturePlayer> getOnlinePlayers() {
            List<FeaturePlayer> players = new ArrayList<>();
            for (UUID uuid : online) players.add(player(uuid));
            return players;
        }

        @Override
        public boolean isOnline(UUID uuid) {
            return online.contains(uuid);
        }

        @Override
        public boolean dispatchConsoleCommand(String command) {
            return false;
        }

        private static FeaturePlayer player(UUID uuid) {
            return (FeaturePlayer) Proxy.newProxyInstance(FeaturePlayer.class.getClassLoader(), new Class<?>[]{FeaturePlayer.class},
                    (proxy, method, arguments) -> {
                        if (method.getName().equals("getUniqueId")) return uuid;
                        if (method.getName().equals("getName")) return "Player" + uuid.getLeastSignificantBits();
                        throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    private @Nullable VoiceApi api() {
        return new VoiceApi() {
            @Override
            public CompletableFuture<VoiceExemptionStatus> voiceExemptions(Collection<UUID> players) {
                queries.add(new ArrayList<>(players));
                if (!answering) {
                    CompletableFuture<VoiceExemptionStatus> failed = new CompletableFuture<>();
                    failed.completeExceptionally(new IllegalStateException("offline"));
                    return failed;
                }
                Set<UUID> asked = new HashSet<>(players);
                Set<UUID> exemptAsked = new HashSet<>(exempt);
                exemptAsked.retainAll(asked);
                Set<UUID> unplacedAsked = new HashSet<>(unplaced);
                unplacedAsked.retainAll(asked);
                return CompletableFuture.completedFuture(new VoiceExemptionStatus(exemptAsked, unplacedAsked));
            }

            @Override
            public CompletableFuture<Void> authorizeVoiceCapture(String minecraftUuid, String reason,
                                                                 @Nullable String ticketId, ActionIssuer issuer) {
                return CompletableFuture.completedFuture(null);
            }
        };
    }
}
