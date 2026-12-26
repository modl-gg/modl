package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.request.PunishmentAcknowledgeRequest;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeldMutesTest {
    private static final long HOUR = 3_600_000L;

    private final UUID uuid = UUID.randomUUID();
    private final AbstractPlayer player = new AbstractPlayer(uuid, "Muted", true);
    private final CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
    private final CachedProfile profile = registry.createProfile(uuid, PlayerConnection.of(new Object()));
    private final FakePlatform platform = new FakePlatform().register(player);
    private final List<PunishmentAcknowledgeRequest> acknowledgements = new ArrayList<>();
    private final PunishmentExecutor executor = new PunishmentExecutor(platform, TestHttpClients.connected(
            new FakeModlHttpClient() {
                @Override
                public CompletableFuture<Void> acknowledgePunishment(PunishmentAcknowledgeRequest request) {
                    acknowledgements.add(request);
                    return CompletableFuture.completedFuture(null);
                }
            }), new Cache(registry), new RecordingPluginLogger(),
            new PunishmentMessageService(new MapLocaleManager().withFallback(path -> path),
                    PanelUrl.of("https://panel.example.com")), false);

    HeldMutesTest() {
        profile.mutes().admit(Collections.<SimplePunishment>emptyList());
    }

    @AfterEach
    void theSnapshotIsNeverAcknowledged() {
        assertEquals(Collections.emptyList(), acknowledgements);
    }

    @Test
    void aHeldMuteMissingFromTheSnapshotIsLifted() {
        profile.mutes().apply(mute("MUTE0001", null));

        reconcile(snapshot(null, null));

        assertNull(profile.mutes().held(MuteSlot.CHAT));
        assertEquals(Collections.emptyList(), platform.broadcasts());
    }

    @Test
    void aHeldMuteStillInForceTakesItsNewExpiry() {
        profile.mutes().apply(mute("MUTE0001", null));
        long expiry = System.currentTimeMillis() + HOUR;

        reconcile(snapshot(null, mute("MUTE0001", expiry)));

        assertEquals(expiry, profile.mutes().held(MuteSlot.CHAT).getExpiration());
        assertEquals(Collections.emptyList(), platform.sentMessages());
        assertEquals(Collections.emptyList(), platform.broadcasts());
    }

    @Test
    void aDifferentMuteInForceReplacesTheHeldOneThroughDelivery() {
        profile.mutes().apply(mute("NEWMUTE1", null));
        SimplePunishment older = mute("OLDMUTE1", null);

        reconcile(snapshot(null, older));

        assertSame(older, profile.mutes().held(MuteSlot.CHAT));
        assertEquals(1, platform.sentMessages().size());
        assertEquals(1, platform.broadcasts().size());
    }

    @Test
    void aMuteInForceThatThisServerMissedIsDelivered() {
        reconcile(snapshot(null, mute("MUTE0001", null)));

        assertNotNull(profile.mutes().held(MuteSlot.CHAT));
        assertEquals(1, platform.sentMessages().size());
    }

    @Test
    void aMuteThatAlreadyExpiredHereIsNotAnnouncedAgain() {
        reconcile(snapshot(null, mute("MUTE0001", System.currentTimeMillis() - 1)));

        assertNull(profile.mutes().held(MuteSlot.CHAT));
        assertEquals(Collections.emptyList(), platform.broadcasts());
    }

    @Test
    void aMuteThatArrivedDuringTheSyncIsKept() {
        profile.mutes().apply(mute("MUTE0001", null));
        HeldMutes held = HeldMutes.of(Collections.singletonList(player), new Cache(registry));
        SimplePunishment arrived = mute("MUTE0002", null);
        profile.mutes().apply(arrived);

        executor.reconcileInForce(Collections.singletonList(snapshot(null, null)), held);

        assertSame(arrived, profile.mutes().held(MuteSlot.CHAT));
    }

    @Test
    void aMuteIssuedAndPardonedDuringTheSyncIsNotBroughtBack() {
        HeldMutes held = HeldMutes.of(Collections.singletonList(player), new Cache(registry));
        SimplePunishment pardoned = mute("MUTE0001", null);
        profile.mutes().apply(pardoned);
        profile.mutes().end(pardoned.getId());

        executor.reconcileInForce(Collections.singletonList(snapshot(null, pardoned)), held);

        assertNull(profile.mutes().held(MuteSlot.CHAT));
        assertEquals(Collections.emptyList(), platform.sentMessages());
    }

    @Test
    void aBanInForceKicksTheOnlinePlayerOnce() {
        SyncResponse.InForce banned = snapshot(ban("BAN00001"), null);

        reconcile(banned);
        reconcile(banned);

        assertNotNull(platform.kickReason(uuid));
        assertEquals(1, platform.broadcasts().size());
    }

    @Test
    void aBanInForceKicksAnOnlinePlayerWithoutAProfile() {
        AbstractPlayer joining = new AbstractPlayer(UUID.randomUUID(), "Joining", true);
        platform.register(joining);

        executor.reconcileInForce(Collections.singletonList(
                new SyncResponse.InForce(joining.getUuid().toString(), "Joining", ban("BAN00001"),
                    Collections.<SimplePunishment>emptyList())),
            HeldMutes.of(Collections.singletonList(joining), new Cache(registry)));

        assertNotNull(platform.kickReason(joining.getUuid()));
    }

    @Test
    void theWholeSnapshotIsReconciledInOneMainThreadTask() {
        int before = platform.mainThreadScheduleCount();

        executor.reconcileInForce(Arrays.asList(snapshot(null, null), snapshot(null, null)),
            HeldMutes.of(Collections.singletonList(player), new Cache(registry)));

        assertEquals(before + 1, platform.mainThreadScheduleCount());
    }

    @Test
    void aVoiceOnlyMuteInForceFillsOnlyTheVoiceSlot() {
        SimplePunishment voiceOnly = channelMute("VOICE001", false, true);

        reconcile(new SyncResponse.InForce(uuid.toString(), "Muted", null, Collections.singletonList(voiceOnly)));

        assertNull(profile.mutes().held(MuteSlot.CHAT));
        assertSame(voiceOnly, profile.mutes().held(MuteSlot.VOICE));
        assertEquals(1, platform.sentMessages().size());
    }

    @Test
    void aWiderScopeMovesTheHeldMuteIntoTheChatSlotWithoutAnnouncingItAgain() {
        profile.mutes().apply(channelMute("MUTE0001", false, true));
        SimplePunishment widened = channelMute("MUTE0001", true, true);

        reconcile(new SyncResponse.InForce(uuid.toString(), "Muted", null, Collections.singletonList(widened)));

        assertSame(widened, profile.mutes().held(MuteSlot.CHAT));
        assertSame(widened, profile.mutes().held(MuteSlot.VOICE));
        assertEquals(Collections.emptyList(), platform.sentMessages());
        assertEquals(Collections.emptyList(), platform.broadcasts());
    }

    @Test
    void aNarrowerScopeReleasesTheChatSlotAndKeepsVoice() {
        profile.mutes().apply(channelMute("MUTE0001", true, true));
        SimplePunishment narrowed = channelMute("MUTE0001", false, true);

        reconcile(new SyncResponse.InForce(uuid.toString(), "Muted", null, Collections.singletonList(narrowed)));

        assertNull(profile.mutes().held(MuteSlot.CHAT));
        assertSame(narrowed, profile.mutes().held(MuteSlot.VOICE));
        assertEquals(Collections.emptyList(), platform.sentMessages());
    }

    @Test
    void overlappingMutesInForceResolvePerSlot() {
        SimplePunishment chat = channelMute("CHAT0001", true, false);
        SimplePunishment voice = channelMute("VOICE001", false, true);

        reconcile(new SyncResponse.InForce(uuid.toString(), "Muted", null, Arrays.asList(chat, voice)));

        assertSame(chat, profile.mutes().held(MuteSlot.CHAT));
        assertSame(voice, profile.mutes().held(MuteSlot.VOICE));
        assertEquals(2, platform.sentMessages().size());
    }

    @Test
    void everyDeliveredMuteIsHeldSoTheChatSlotOutlivesAnExpiringChatOnlyMute() {
        SimplePunishment chatOnly = channelMute("CHAT0001", true, false);
        SimplePunishment both = channelMute("BOTH0001", true, true);

        reconcile(new SyncResponse.InForce(uuid.toString(), "Muted", null, Arrays.asList(chatOnly, both)));
        profile.mutes().end("CHAT0001");

        assertSame(both, profile.mutes().chat());
        assertSame(both, profile.mutes().voice());
    }

    @Test
    void aSecondDeliveryOfTheSameMutesIsStateAndAnnouncesNothing() {
        SimplePunishment chatOnly = channelMute("CHAT0001", true, false);
        SimplePunishment both = channelMute("BOTH0001", true, true);
        SyncResponse.InForce inForce = new SyncResponse.InForce(uuid.toString(), "Muted", null,
            Arrays.asList(chatOnly, both));

        reconcile(inForce);
        profile.mutes().end("BOTH0001");
        reconcile(inForce);

        assertTrue(profile.mutes().holds("BOTH0001"));
        assertEquals(2, platform.sentMessages().size());
        assertEquals(2, platform.broadcasts().size());
    }

    @Test
    void theFirstSnapshotOfAnAdoptedPlayerMutesWithoutAnnouncing() {
        AbstractPlayer adopted = new AbstractPlayer(UUID.randomUUID(), "Adopted", true);
        platform.register(adopted);
        CachedProfile adoptedProfile = registry.createProfile(adopted.getUuid(), PlayerConnection.of(new Object()));
        SimplePunishment held = mute("MUTE0001", null);
        SyncResponse.InForce inForce = new SyncResponse.InForce(adopted.getUuid().toString(), "Adopted", null,
            Collections.singletonList(held));

        executor.reconcileInForce(Collections.singletonList(inForce),
            HeldMutes.of(Collections.singletonList(adopted), new Cache(registry)));

        assertSame(held, adoptedProfile.mutes().chat());
        assertEquals(Collections.emptyList(), platform.sentMessages());
        assertEquals(Collections.emptyList(), platform.broadcasts());
    }

    private void reconcile(SyncResponse.InForce inForce) {
        executor.reconcileInForce(Collections.singletonList(inForce), HeldMutes.of(Collections.singletonList(player), new Cache(registry)));
    }

    private SyncResponse.InForce snapshot(@Nullable SimplePunishment ban, @Nullable SimplePunishment mute) {
        return new SyncResponse.InForce(uuid.toString(), "Muted", ban,
            mute != null ? Collections.singletonList(mute) : Collections.<SimplePunishment>emptyList());
    }

    private static SimplePunishment mute(String id, @Nullable Long expiration) {
        return new SimplePunishment("MUTE", "MUTE", expiration, "Spam", id, null, null, null, true, 1, false, true, false);
    }

    private static SimplePunishment channelMute(String id, boolean chat, boolean voice) {
        return new SimplePunishment("MUTE", "MUTE", null, "Spam", id, null, null, null, true, 1, false, chat, voice);
    }

    private static SimplePunishment ban(String id) {
        return new SimplePunishment("BAN", "BAN", null, "Cheating", id, null, null, null, true, 2, false, true, false);
    }
}
