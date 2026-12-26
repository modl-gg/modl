package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.api.http.request.PunishmentAcknowledgeRequest;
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
import gg.modl.minecraft.core.util.Java8Collections;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishmentExecutorTest {
    private static final String MUTE_ID = "MUTE0001";
    private static final String VOICE_TOGGLED_ID = "MUTE0007";
    private static final long MODIFIED_AT = System.currentTimeMillis();
    private static final long DURATION = 3_600_000L;

    private final UUID player = UUID.randomUUID();
    private final CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
    private final CachedProfile profile = registry.createProfile(player, PlayerConnection.of(new Object()));
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final PunishmentExecutor executor = new PunishmentExecutor(new FakePlatform(), null, new Cache(registry),
            logger, null, false);

    PunishmentExecutorTest() {
        profile.mutes().apply(new SimplePunishment("MUTE", "MUTE", null, "Spam", MUTE_ID, null, null, null, true, 1, false, true, false));
    }

    @ParameterizedTest
    @EnumSource(value = Modification.Type.class, names = {"MANUAL_PARDON", "APPEAL_ACCEPT", "SYSTEM_PARDON", "ROLLBACK"})
    void anEndingModificationReleasesAConnectedMutedPlayer(Modification.Type type) {
        modify(MUTE_ID, type);

        assertFalse(profile.mutes().isChatMuted());
    }

    @Test
    void aRejectedAppealKeepsTheMute() {
        modify(MUTE_ID, Modification.Type.APPEAL_REJECT);

        assertTrue(profile.mutes().isChatMuted());
    }

    @Test
    void rollingBackAnotherPunishmentKeepsTheMute() {
        modify("OTHER001", Modification.Type.ROLLBACK);

        assertTrue(profile.mutes().isChatMuted());
    }

    @Test
    void theOutcomeOfSeveralDurationChangesIsAppliedOnce() {
        change(outcome(false, MODIFIED_AT + 2 * DURATION),
                modification("MANUAL_DURATION_CHANGE", DURATION), modification("APPEAL_DURATION_CHANGE", 5 * DURATION));

        assertEquals(MODIFIED_AT + 2 * DURATION, profile.mutes().held(MuteSlot.CHAT).getExpiration());
    }

    @Test
    void anOutcomeWithoutAnExpiryMakesTheMutePermanent() {
        profile.mutes().apply(profile.mutes().held(MuteSlot.CHAT).withExpiration(MODIFIED_AT + DURATION));

        change(outcome(false, null), modification("APPEAL_DURATION_CHANGE", 0L));

        assertNull(profile.mutes().held(MuteSlot.CHAT).getExpiration());
    }

    @Test
    void anEndedOutcomeReleasesTheMuteWhateverTheListSays() {
        change(outcome(true, null), modification("MANUAL_DURATION_CHANGE", DURATION));

        assertFalse(profile.mutes().isChatMuted());
    }

    @Test
    void durationChangesWithoutAnOutcomeChangeNothing() {
        profile.mutes().apply(profile.mutes().held(MuteSlot.CHAT).withExpiration(MODIFIED_AT + DURATION));

        change(null, modification("MANUAL_DURATION_CHANGE", 9 * DURATION));

        assertEquals(MODIFIED_AT + DURATION, profile.mutes().held(MuteSlot.CHAT).getExpiration());
    }

    @Test
    void anAppealRejectionLeavesTheMuteWithoutAWarning() {
        change(null, modification("APPEAL_REJECT", 0L));

        assertTrue(profile.mutes().isChatMuted());
        assertNull(profile.mutes().held(MuteSlot.CHAT).getExpiration());
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SET_ALT_BLOCKING_TRUE", "SET_ALT_BLOCKING_FALSE", "SET_WIPING_TRUE", "SET_WIPING_FALSE",
            "AUTOMATED_CONFIRMED", "SET_VOICE_MUTE_TRUE", "SET_VOICE_MUTE_FALSE"})
    void aChangeThatServersDoNotEnforceLeavesTheMuteAndItsExpiryWithoutAWarning(String type) {
        profile.mutes().apply(profile.mutes().held(MuteSlot.CHAT).withExpiration(MODIFIED_AT + DURATION));

        change(null, modification(type, 0L));

        assertTrue(profile.mutes().isChatMuted());
        assertEquals(MODIFIED_AT + DURATION, profile.mutes().held(MuteSlot.CHAT).getExpiration());
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void aPendingBanDeliveredTwiceByOverlappingSyncsIsEnforcedOnce() {
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(player, "Player", true));
        List<PunishmentAcknowledgeRequest> acknowledgements = new ArrayList<>();
        PunishmentExecutor enforcing = enforcingExecutor(platform, acknowledgements);
        SyncResponse.PendingPunishment ban = new SyncResponse.PendingPunishment(player.toString(), "Player",
                new SimplePunishment("BAN", "BAN", null, "Cheating", "BAN00001", null, null, null, false, 2, false, true, false));

        enforcing.processPendingPunishment(ban);
        enforcing.processPendingPunishment(ban);

        assertEquals(1, platform.broadcasts().size());
        assertEquals(2, acknowledgements.size());
        for (PunishmentAcknowledgeRequest acknowledgement : acknowledgements) assertTrue(acknowledgement.isSuccess());
    }

    @Test
    void aSilentPunishmentIsEnforcedWithoutAPublicBroadcast() {
        UUID muted = UUID.randomUUID();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(muted, "Quiet", true));
        List<PunishmentAcknowledgeRequest> acknowledgements = new ArrayList<>();
        CachedProfile mutedProfile = registry.createProfile(muted, PlayerConnection.of(new Object()));

        enforcingExecutor(platform, acknowledgements).processPendingPunishment(new SyncResponse.PendingPunishment(
                muted.toString(), "Quiet", new SimplePunishment("MUTE", "MUTE", null, "Spam", "MUTE0002",
                        null, null, null, true, 1, true, true, false)));

        assertTrue(mutedProfile.mutes().isChatMuted());
        assertEquals(Collections.emptyList(), platform.broadcasts());
        assertTrue(acknowledgements.get(0).isSuccess());
    }

    @Test
    void aMutedPlayerWhoIsOnlineIsToldAtOnce() {
        UUID muted = UUID.randomUUID();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(muted, "Loud", true));
        registry.createProfile(muted, PlayerConnection.of(new Object()));

        enforcingExecutor(platform, new ArrayList<>()).processPendingPunishment(new SyncResponse.PendingPunishment(
                muted.toString(), "Loud", new SimplePunishment("MUTE", "MUTE", null, "Spam", "MUTE0003",
                        null, null, null, true, 1, true, true, false)));

        assertEquals(1, platform.sentMessages().size());
        assertEquals(muted, platform.sentMessages().get(0).uuid());
    }

    @Test
    void aMutedPlayerWhoIsOfflineIsNotMessaged() {
        UUID muted = UUID.randomUUID();
        FakePlatform platform = new FakePlatform();
        registry.createProfile(muted, PlayerConnection.of(new Object()));

        enforcingExecutor(platform, new ArrayList<>()).processPendingPunishment(new SyncResponse.PendingPunishment(
                muted.toString(), "Away", new SimplePunishment("MUTE", "MUTE", null, "Spam", "MUTE0004",
                        null, null, null, true, 1, true, true, false)));

        assertEquals(Collections.emptyList(), platform.sentMessages());
    }

    @Test
    void aMuteThatCoversNoEnforcedChannelIsAcknowledgedWithoutMutingChatTellingThePlayerOrAnnouncingIt() {
        UUID muted = UUID.randomUUID();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(muted, "Quiet", true));
        CachedProfile mutedProfile = registry.createProfile(muted, PlayerConnection.of(new Object()));
        List<PunishmentAcknowledgeRequest> acknowledgements = new ArrayList<>();

        enforcingExecutor(platform, acknowledgements).processPendingPunishment(new SyncResponse.PendingPunishment(
                muted.toString(), "Quiet", new SimplePunishment("MUTE", "MUTE", null, "Voice", "MUTE0005",
                        null, null, null, true, 1, false, false, false)));

        assertFalse(mutedProfile.mutes().isChatMuted());
        assertNull(mutedProfile.mutes().held(MuteSlot.VOICE));
        assertEquals(Collections.emptyList(), platform.sentMessages());
        assertEquals(Collections.emptyList(), platform.broadcasts());
        assertTrue(acknowledgements.get(0).isSuccess());
    }

    @Test
    void aMuteChannelPushTurnsVoiceOffOnTheHeldMuteAndKeepsChat() {
        profile.mutes().apply(chatAndVoice(true));

        enforcingExecutor(new FakePlatform(), new ArrayList<>()).changeMuteChannels(channels(player, true, false));

        assertNull(profile.mutes().held(MuteSlot.VOICE));
        assertEquals(MUTE_ID, profile.mutes().held(MuteSlot.CHAT).getId());
        assertTrue(profile.mutes().holds(VOICE_TOGGLED_ID));
    }

    @Test
    void aMuteChannelPushForAPardonedMuteLeavesItEnded() {
        profile.mutes().apply(chatAndVoice(true));
        PunishmentExecutor enforcing = enforcingExecutor(new FakePlatform(), new ArrayList<>());

        modify(VOICE_TOGGLED_ID, Modification.Type.MANUAL_PARDON);
        enforcing.changeMuteChannels(channels(player, true, true));

        assertFalse(profile.mutes().holds(VOICE_TOGGLED_ID));
        assertNull(profile.mutes().held(MuteSlot.VOICE));
    }

    @Test
    void aMuteChannelPushLeavesEveryOtherMuteAsItIs() {
        profile.mutes().apply(chatAndVoice(true));
        PunishmentExecutor enforcing = enforcingExecutor(new FakePlatform(), new ArrayList<>());

        modify(MUTE_ID, Modification.Type.MANUAL_PARDON);
        enforcing.processPendingPunishment(new SyncResponse.PendingPunishment(player.toString(), "Player",
                new SimplePunishment("MUTE", "MUTE", null, "Voice", "MUTE0008", null, null, null, true, 1, false, false, true)));
        enforcing.changeMuteChannels(channels(player, true, false));

        assertFalse(profile.mutes().holds(MUTE_ID));
        assertEquals("MUTE0008", profile.mutes().held(MuteSlot.VOICE).getId());
        assertEquals(VOICE_TOGGLED_ID, profile.mutes().held(MuteSlot.CHAT).getId());
    }

    @Test
    void twoMuteChannelPushesQueuedBeforeTheMainThreadRunsEndWithTheLaterOne() {
        UUID muted = UUID.randomUUID();
        CachedProfile mutedProfile = registry.createProfile(muted, PlayerConnection.of(new Object()));
        mutedProfile.mutes().apply(chatAndVoice(true));
        FakePlatform platform = new FakePlatform().autoRunMainThread(false);
        PunishmentExecutor enforcing = enforcingExecutor(platform, new ArrayList<>());

        enforcing.changeMuteChannels(channels(muted, true, false));
        enforcing.changeMuteChannels(channels(muted, true, true));
        platform.runScheduledTasks();

        assertEquals(VOICE_TOGGLED_ID, mutedProfile.mutes().held(MuteSlot.VOICE).getId());
    }

    @Test
    void aSyncAnswerRequestedBeforeAMuteChannelPushKeepsThePushedState() {
        UUID muted = UUID.randomUUID();
        CachedProfile mutedProfile = registry.createProfile(muted, PlayerConnection.of(new Object()));
        mutedProfile.mutes().apply(chatAndVoice(true));
        PunishmentExecutor enforcing = enforcingExecutor(new FakePlatform(), new ArrayList<>());
        HeldMutes atRequest = HeldMutes.of(Collections.singletonList(new AbstractPlayer(muted, "Toggled", true)),
                new Cache(registry));

        enforcing.changeMuteChannels(channels(muted, true, false));
        enforcing.reconcileInForce(inForce(muted, chatAndVoice(true)), atRequest);

        assertNull(mutedProfile.mutes().held(MuteSlot.VOICE));
        assertTrue(mutedProfile.mutes().isChatMuted());
    }

    private static SimplePunishment chatAndVoice(boolean voice) {
        return new SimplePunishment("MUTE", "MUTE", null, "Spam", VOICE_TOGGLED_ID, null, null, null, true, 1, false, true, voice);
    }

    private static MuteChannelChange channels(UUID muted, boolean chat, boolean voice) {
        return new MuteChannelChange(muted.toString(), VOICE_TOGGLED_ID, chat, voice);
    }

    private static List<SyncResponse.InForce> inForce(UUID muted, SimplePunishment mute) {
        return Collections.singletonList(new SyncResponse.InForce(muted.toString(), "Toggled", null,
                Collections.singletonList(mute)));
    }

    @Test
    void aPendingMuteThatIsAlreadyTheCachedActiveMuteIsNotAnnouncedAgain() {
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(player, "Player", true));
        List<PunishmentAcknowledgeRequest> acknowledgements = new ArrayList<>();

        enforcingExecutor(platform, acknowledgements).processPendingPunishment(new SyncResponse.PendingPunishment(
                player.toString(), "Player", profile.mutes().held(MuteSlot.CHAT)));

        assertEquals(Collections.emptyList(), platform.broadcasts());
        assertEquals(1, acknowledgements.size());
        assertTrue(acknowledgements.get(0).isSuccess());
    }

    @Test
    void aBanOrMuteForAPlayerWhoIsNotHereIsAnnouncedButNotAcknowledged() {
        FakePlatform platform = new FakePlatform();
        List<PunishmentAcknowledgeRequest> acknowledgements = new ArrayList<>();
        PunishmentExecutor enforcing = enforcingExecutor(platform, acknowledgements);
        UUID absent = UUID.randomUUID();

        enforcing.processPendingPunishment(pending(absent, "BAN", 2, "BAN00002"));
        enforcing.processPendingPunishment(pending(absent, "MUTE", 1, "MUTE0009"));

        assertEquals(2, platform.broadcasts().size());
        assertEquals(Collections.emptyList(), acknowledgements);
    }

    @Test
    void aPunishmentAnnouncedWhileThePlayerWasAwayIsAcknowledgedOnceTheyAreHereWithoutAnotherAnnouncement() {
        FakePlatform platform = new FakePlatform();
        List<PunishmentAcknowledgeRequest> acknowledgements = new ArrayList<>();
        PunishmentExecutor enforcing = enforcingExecutor(platform, acknowledgements);
        UUID returning = UUID.randomUUID();
        SyncResponse.PendingPunishment mute = pending(returning, "MUTE", 1, "MUTE0010");

        enforcing.processPendingPunishment(mute);
        platform.register(new AbstractPlayer(returning, "Target", true));
        enforcing.processPendingPunishment(mute);

        assertEquals(1, platform.broadcasts().size());
        assertEquals(Collections.singletonList(
                new PunishmentAcknowledgeRequest("MUTE0010", returning.toString(), true)), acknowledgements);
    }

    @Test
    void aKickForAPlayerWhoAlreadyLeftIsAcknowledged() {
        List<PunishmentAcknowledgeRequest> acknowledgements = new ArrayList<>();
        UUID absent = UUID.randomUUID();

        enforcingExecutor(new FakePlatform(), acknowledgements).processPendingPunishment(pending(absent, "KICK", 0, "KICK0001"));

        assertEquals(Collections.singletonList(new PunishmentAcknowledgeRequest("KICK0001", absent.toString(), true)),
                acknowledgements);
    }

    @Test
    void aMuteFromTheFirstSnapshotIsNotAnnouncedByALaterPush() {
        UUID adopted = UUID.randomUUID();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(adopted, "Toggled", true));
        registry.createProfile(adopted, PlayerConnection.of(new Object()));
        PunishmentExecutor enforcing = enforcingExecutor(platform, new ArrayList<>());
        SimplePunishment mute = chatAndVoice(false);

        enforcing.reconcileInForce(inForce(adopted, mute), HeldMutes.of(platform.getOnlinePlayers(), new Cache(registry)));
        enforcing.processPendingPunishment(new SyncResponse.PendingPunishment(adopted.toString(), "Toggled", mute));

        assertEquals(Collections.emptyList(), platform.broadcasts());
        assertEquals(Collections.emptyList(), platform.sentMessages());
    }

    @Test
    void aRefusedAcknowledgementIsReportedAndTheBanStaysCarriedOut() {
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(player, "Player", true));
        PunishmentExecutor enforcing = enforcingExecutor(platform, request ->
                Java8Collections.failedFuture(new ApiClientException(404, "Punishment not found")));

        enforcing.processPendingPunishment(pending(player, "BAN", 2, "BAN00003"));

        assertNotNull(platform.kickReason(player));
        assertEquals(1, logger.warnings().size());
        assertTrue(logger.warnings().get(0).contains("Failed to acknowledge punishment BAN00003"));
    }

    @Test
    void aPunishmentForAnInvalidPlayerIdIsSkippedWithAWarning() {
        List<PunishmentAcknowledgeRequest> acknowledgements = new ArrayList<>();

        enforcingExecutor(new FakePlatform(), acknowledgements).processPendingPunishment(new SyncResponse.PendingPunishment(
                "not-an-id", "Nobody", chatAndVoice(false)));

        assertEquals(1, logger.warnings().size());
        assertEquals(Collections.emptyList(), acknowledgements);
    }

    private static SyncResponse.PendingPunishment pending(UUID target, String category, int ordinal, String id) {
        return new SyncResponse.PendingPunishment(target.toString(), "Target", new SimplePunishment(category, category, null,
                "Reason", id, null, null, null, false, ordinal, false, true, false));
    }

    private PunishmentExecutor enforcingExecutor(FakePlatform platform, List<PunishmentAcknowledgeRequest> acknowledgements) {
        return enforcingExecutor(platform, request -> {
            acknowledgements.add(request);
            return CompletableFuture.completedFuture(null);
        });
    }

    private PunishmentExecutor enforcingExecutor(FakePlatform platform,
                                                 Function<PunishmentAcknowledgeRequest, CompletableFuture<Void>> acknowledge) {
        FakeModlHttpClient client = new FakeModlHttpClient() {
            @Override
            public CompletableFuture<Void> acknowledgePunishment(PunishmentAcknowledgeRequest request) {
                return acknowledge.apply(request);
            }
        };
        MapLocaleManager locale = new MapLocaleManager().withFallback(path -> path);
        return new PunishmentExecutor(platform, TestHttpClients.connected(client), new Cache(registry), logger,
                new PunishmentMessageService(locale,
                        PanelUrl.of("https://panel.example.com")), false);
    }

    private void modify(String punishmentId, Modification.Type type) {
        change(punishmentId, null, modification(type.name(), null));
    }

    private void change(SyncResponse.@Nullable PunishmentOutcome outcome, SyncResponse.PunishmentModification... modifications) {
        change(MUTE_ID, outcome, modifications);
    }

    private void change(String punishmentId, SyncResponse.@Nullable PunishmentOutcome outcome,
                        SyncResponse.PunishmentModification... modifications) {
        executor.processModifiedPunishment(new SyncResponse.ModifiedPunishment(player.toString(), "Player",
                new SyncResponse.PunishmentWithModifications(punishmentId, Arrays.asList(modifications), outcome)));
    }

    private static SyncResponse.PunishmentOutcome outcome(boolean ended, @Nullable Long expiration) {
        return new SyncResponse.PunishmentOutcome(ended, expiration);
    }

    private static SyncResponse.PunishmentModification modification(String type, @Nullable Long duration) {
        return new SyncResponse.PunishmentModification(type, MODIFIED_AT, duration);
    }
}
