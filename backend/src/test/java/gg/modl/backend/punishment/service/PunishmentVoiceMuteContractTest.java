package gg.modl.backend.punishment.service;

import static gg.modl.backend.punishment.repository.PunishmentStore.MUTE;
import static gg.modl.backend.punishment.service.PunishmentFlows.DAY;
import static gg.modl.backend.punishment.service.PunishmentFlows.MOD;
import static gg.modl.backend.punishment.service.PunishmentFlows.idsOf;
import static gg.modl.backend.punishment.service.PunishmentFlows.request;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.CHAT_MUTE;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.VOICE_MUTE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import gg.modl.backend.player.sync.SyncResult;
import gg.modl.backend.punishment.data.MuteChannels;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.dto.request.AddModificationRequest;
import gg.modl.backend.punishment.dto.request.MinecraftCreatePunishmentRequest;
import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import gg.modl.backend.punishment.enforcement.MuteChannelResolver;
import gg.modl.backend.punishment.enforcement.TestMuteChannelRules;
import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.punishment.type.PunishmentTypeLookup;
import gg.modl.backend.punishment.type.VoiceScope;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.io.TempDir;

class PunishmentVoiceMuteContractTest {
    private static final long HOUR = Duration.ofHours(1).toMillis();

    private final Server server = TestServers.server("Demo", "owner@example.com");
    private final PunishmentTypesFixture types = new PunishmentTypesFixture();
    private final PunishmentFlows flows = new PunishmentFlows(server, types);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aMuteIssuedWithoutAVoiceChoiceStoresTheVoiceToggleDefaultOfItsScope(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("defaults");
            String chatAndVoice = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(MUTE, null, null, DAY));
            String chatOnly = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(CHAT_MUTE, null, null, DAY));

            assertThat(services.store().punishment(chatAndVoice).data().voiceMuteOverride()).contains(true);
            assertThat(services.store().punishment(chatOnly).data().voiceMuteOverride()).contains(false);
        }
    }

    @SqlContractTest
    void aVoiceOnlyMuteStartsBesideARunningChatOnlyMuteAndBothSlotsAreDelivered(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("talker");
            String chat = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(CHAT_MUTE, null, null, 7 * DAY));
            database.clock().advance(Duration.ofSeconds(1));
            String voice = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(VOICE_MUTE, null, null, DAY));

            assertThat(services.store().punishment(voice).isUnstarted()).isFalse();
            assertThat(flows.login(services, player))
                .extracting(SimplePunishmentView::id, SimplePunishmentView::channels)
                .containsExactlyInAnyOrder(tuple(chat, new MuteChannels(true, false)), tuple(voice, new MuteChannels(false, true)));
        }
    }

    @SqlContractTest
    void aChatOnlyMuteStartsBesideARunningVoiceOnlyMute(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("speaker");
            services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(VOICE_MUTE, null, null, 7 * DAY));
            database.clock().advance(Duration.ofSeconds(1));
            String chat = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(CHAT_MUTE, null, null, DAY));

            assertThat(services.store().punishment(chat).isUnstarted()).isFalse();
            assertThat(flows.login(services, player)).extracting(SimplePunishmentView::channels)
                .containsExactlyInAnyOrder(new MuteChannels(true, false), new MuteChannels(false, true));
        }
    }

    @SqlContractTest
    void aMuteWaitsOnlyWhileEveryChannelItCoversIsTaken(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("repeat");
            String chatOnly = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(CHAT_MUTE, null, null, 7 * DAY));
            database.clock().advance(Duration.ofSeconds(1));
            String both = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(MUTE, null, null, DAY));
            database.clock().advance(Duration.ofSeconds(1));
            String queued = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(MUTE, null, null, DAY));

            assertThat(services.store().punishment(both).isUnstarted()).isFalse();
            assertThat(services.store().punishment(queued).isUnstarted()).isTrue();
            assertThat(flows.login(services, player))
                .extracting(SimplePunishmentView::id, SimplePunishmentView::channels)
                .containsExactlyInAnyOrder(tuple(chatOnly, new MuteChannels(true, false)), tuple(both, new MuteChannels(true, true)));
        }
    }

    @SqlContractTest
    void aChatAndVoiceMuteBesideAShorterChatOnlyMuteIsDeliveredWithChatSoChatStaysMutedAfterTheShorterOneEnds(
            DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("handover");
            String chatOnly = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(CHAT_MUTE, null, null, HOUR));
            database.clock().advance(Duration.ofSeconds(1));
            String both = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(MUTE, null, null, 7 * DAY));

            assertThat(flows.login(services, player))
                .extracting(SimplePunishmentView::id, SimplePunishmentView::channels)
                .containsExactly(tuple(chatOnly, new MuteChannels(true, false)), tuple(both, new MuteChannels(true, true)));
            for (String delivered : List.of(chatOnly, both)) {
                services.lifecycle().acknowledgePunishment(server, PunishmentStore.uuidOf(player), delivered, true);
            }
            assertThat(flows.sync(database, services, List.of(player)).data().inForce()).singleElement().satisfies(inForce -> {
                assertThat(inForce.mutes())
                    .extracting(SimplePunishmentView::id, SimplePunishmentView::channels)
                    .containsExactly(tuple(chatOnly, new MuteChannels(true, false)), tuple(both, new MuteChannels(true, true)));
            });

            database.clock().advance(Duration.ofHours(2));

            assertThat(flows.sync(database, services, List.of(player)).data().inForce()).singleElement().satisfies(inForce -> {
                assertThat(inForce.mutes())
                    .extracting(SimplePunishmentView::id, SimplePunishmentView::channels)
                    .containsExactly(tuple(both, new MuteChannels(true, true)));
            });
        }
    }

    @SqlContractTest
    void turningVoiceOffOnTheHolderStartsAQueuedVoiceOnlyMute(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            services.store().addPlayers(List.of("online"), true);
            String player = "online";
            String holder = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(MUTE, null, null, 7 * DAY));
            database.clock().advance(Duration.ofSeconds(1));
            String voiceOnly = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(VOICE_MUTE, null, null, DAY));
            assertThat(services.store().punishment(voiceOnly).isUnstarted()).isTrue();

            services.mutations().toggleOption(server, holder, "voice", false, "Moderator", null, Shortenings.PERMITTED);

            assertThat(services.store().punishment(voiceOnly).isUnstarted()).isFalse();
            verifyMuteChannelsPushed(services, holder);
        }
    }

    @SqlContractTest
    void turningVoiceOffOnTheHolderFromThePanelStartsAQueuedVoiceOnlyMute(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            services.store().addPlayers(List.of("panel"), true);
            String player = "panel";
            String holder = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(MUTE, null, null, 7 * DAY));
            database.clock().advance(Duration.ofSeconds(1));
            String voiceOnly = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(VOICE_MUTE, null, null, DAY));
            assertThat(services.store().punishment(voiceOnly).isUnstarted()).isTrue();

            services.mutations().addModification(server, PunishmentStore.uuidOf(player), holder,
                new AddModificationRequest(PunishmentModificationType.SET_VOICE_MUTE_FALSE, "Moderator", "staff-1", null, "Reviewed", null),
                Shortenings.PERMITTED);

            assertThat(services.store().punishment(holder).data().voiceMuteOverride()).contains(false);
            assertThat(services.store().punishment(voiceOnly).isUnstarted()).isFalse();
            verifyMuteChannelsPushed(services, holder);
        }
    }

    @SqlContractTest
    void aVoiceOnlyMuteWaitsUnstartedWhileVoiceMutesAreOffWhetherThePlayerIsOnlineOrNot(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            AtomicBoolean voiceMutes = new AtomicBoolean(false);
            PunishmentServices services = PunishmentServices.on(database, PunishmentStore.on(database), types.types(),
                types.thresholds(), voiceMutes::get);
            services.store().addPlayers(List.of("present"), true);
            String offline = services.store().addPlayer("absent");
            String online = services.issueFromPanel(server, PunishmentStore.uuidOf("present"), MOD,
                request(VOICE_MUTE, null, null, DAY));
            String waiting = services.issueFromPanel(server, PunishmentStore.uuidOf(offline), MOD,
                request(VOICE_MUTE, null, null, DAY));

            SyncResult whileOff = flows.sync(database, services, List.of("present"));
            assertThat(idsOf(whileOff.data().pendingPunishments())).doesNotContain(online);
            assertThat(whileOff.data().inForce()).allSatisfy(inForce -> assertThat(inForce.mutes()).isEmpty());
            assertThat(flows.login(services, offline)).isEmpty();
            database.clock().advance(Duration.ofDays(2));
            assertThat(services.store().punishment(online).getStarted()).isNull();
            assertThat(services.store().punishment(waiting).getStarted()).isNull();

            voiceMutes.set(true);

            assertThat(idsOf(flows.sync(database, services, List.of("present")).data().pendingPunishments())).contains(online);
            assertThat(flows.login(services, offline)).extracting(SimplePunishmentView::id).containsExactly(waiting);
            services.lifecycle().acknowledgePunishment(server, PunishmentStore.uuidOf("present"), online, true);
            assertThat(services.store().activeUntil(online)).isEqualTo(database.clock().instant().plusMillis(DAY));
        }
    }

    @SqlContractTest
    void aVoiceOnlyMuteKeepsItsScopeAfterItsTypeIsDeletedOrStopsMuting(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("deleted");
            String voiceOnly = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(VOICE_MUTE, null, null, DAY));
            Punishment stored = services.store().punishment(voiceOnly);

            List<Runnable> typeChanges = List.of(() -> types.stopMuting(VOICE_MUTE), () -> types.delete(VOICE_MUTE));
            for (Runnable typeChange : typeChanges) {
                typeChange.run();

                assertThat(TestMuteChannelRules.enforcing(services.statusCalculator())
                    .forRequest(PunishmentTypeLookup.of(server, types.types())).enforced(stored))
                    .isEqualTo(new MuteChannels(false, true));
                assertThat(flows.login(services, player)).extracting(SimplePunishmentView::channels)
                    .containsExactly(new MuteChannels(false, true));
            }
        }
    }

    @SqlContractTest
    void aConsoleMuteStoresTheVoiceChoiceOfItsTypeSoALaterScopeChangeKeepsIt(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("console");
            String manual = services.lifecycle().createMinecraftPunishment(server, consoleMute(player, MUTE));
            String chatOnly = services.lifecycle().createMinecraftPunishment(server, consoleMute(player, CHAT_MUTE));

            assertThat(services.store().punishment(manual).data().voiceMuteOverride()).contains(true);
            assertThat(services.store().punishment(chatOnly).data().voiceMuteOverride()).contains(false);

            types.scope(MUTE, VoiceScope.CHAT);
            types.scope(CHAT_MUTE, VoiceScope.CHAT_AND_VOICE);
            MuteChannelResolver channels = TestMuteChannelRules.enforcing(services.statusCalculator())
                .forRequest(PunishmentTypeLookup.of(server, types.types()));
            assertThat(channels.enforced(services.store().punishment(manual))).isEqualTo(new MuteChannels(true, true));
            assertThat(channels.enforced(services.store().punishment(chatOnly))).isEqualTo(new MuteChannels(true, false));

            types.scope(CHAT_MUTE, VoiceScope.VOICE);
            assertThat(TestMuteChannelRules.enforcing(services.statusCalculator())
                .forRequest(PunishmentTypeLookup.of(server, types.types()))
                .enforced(services.store().punishment(chatOnly))).isEqualTo(new MuteChannels(false, true));
        }
    }

    private void verifyMuteChannelsPushed(PunishmentServices services, String holder) {
        verify(services.realtime()).muteChannelsChanged(eq(server),
            argThat(current -> current.punishment().getId().equals(holder)
                && current.punishment().data().voiceMuteOverride().equals(Optional.of(false))));
        verify(services.realtime(), never()).punishmentModified(eq(server),
            argThat(changed -> changed.punishment().getId().equals(holder)));
    }

    private static MinecraftCreatePunishmentRequest consoleMute(String player, int ordinal) {
        return new MinecraftCreatePunishmentRequest(PunishmentStore.uuidOf(player).toString(), "Console", null, ordinal,
            "Spam", DAY, null, null, null, null, null, true);
    }
}
