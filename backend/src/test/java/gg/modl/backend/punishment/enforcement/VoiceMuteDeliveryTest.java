package gg.modl.backend.punishment.enforcement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.notification.PlayerNotificationLinks;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.PlayerPresence;
import gg.modl.backend.player.sync.MinecraftSyncService;
import gg.modl.backend.player.sync.MinecraftSyncService.OnlinePlayerInput;
import gg.modl.backend.player.sync.StaffNotices;
import gg.modl.backend.player.sync.SyncActiveStaffService;
import gg.modl.backend.player.sync.SyncInForceView;
import gg.modl.backend.player.sync.SyncProtoFactory;
import gg.modl.backend.player.sync.SyncResult;
import gg.modl.backend.player.sync.SyncStaffEventService;
import gg.modl.backend.punishment.data.MuteChannels;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentData;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.type.DurationDetail;
import gg.modl.backend.punishment.type.OffenseLevelDurations;
import gg.modl.backend.punishment.type.PunishmentDurations;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.type.VoiceScope;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.SimplePunishmentProto;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.SimplePunishment;
import gg.modl.proto.modl.v1.SyncMuteChannels;
import gg.modl.proto.modl.v1.SyncPendingPunishment;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class VoiceMuteDeliveryTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID PLAYER = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final String PLAYER_ID = "player0000000001";
    private static final int CHAT_TYPE = 20;
    private static final int VOICE_TYPE = 21;

    private final Server server = TestServers.server("server", "admin@example.com");
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final PlayerRepository players = mock(PlayerRepository.class);
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final PunishmentTypeService types = mock(PunishmentTypeService.class);
    private final RealtimeEventPublisher realtime = mock(RealtimeEventPublisher.class);
    private final IssuerNameResolver issuers = mock(IssuerNameResolver.class);
    private final PlayerStatusCalculator calculator =
        new PlayerStatusCalculator(types, mock(OffenderThresholdSettingsService.class), clock);

    @Test
    void aVoiceOnlyMuteNeverMutesChat() {
        givenTypes();
        Punishment voice = mute("VOICE001", VOICE_TYPE, 60);

        List<SimplePunishmentView> delivered = delivered(List.of(voice));

        assertThat(delivered).singleElement().satisfies(view -> {
            SimplePunishment wire = SimplePunishmentProto.of(view);
            assertThat(wire.hasMutesChat()).isTrue();
            assertThat(wire.getMutesChat()).isFalse();
            assertThat(wire.getMutesVoice()).isTrue();
        });
    }

    @Test
    void anExistingMuteKeepsMutingChatAndNowMutesVoice() {
        givenTypes();
        Punishment existing = mute("EXIST001", CHAT_TYPE, 60);

        SimplePunishment wire = SimplePunishmentProto.of(delivered(List.of(existing)).getFirst());

        assertThat(wire.getMutesChat()).isTrue();
        assertThat(wire.getMutesVoice()).isTrue();
    }

    @Test
    void aStaffToggleTakesVoiceOffAMute() {
        givenTypes();
        Punishment chatOnly = mute("CHAT0001", CHAT_TYPE, 60);
        chatOnly.data().setVoiceMute(false);

        SimplePunishment wire = SimplePunishmentProto.of(delivered(List.of(chatOnly)).getFirst());

        assertThat(wire.getMutesChat()).isTrue();
        assertThat(wire.getMutesVoice()).isFalse();
    }

    @Test
    void voiceToggleModificationsStayOffTheMinecraftWire() {
        givenTypes();
        Punishment toggled = mute("TOGL0001", CHAT_TYPE, 60);
        toggled.getModifications().add(new PunishmentModification("MOD00001", "SET_VOICE_MUTE_FALSE", NOW, "Mod", null,
            "", null, null, null));
        toggled.getModifications().add(new PunishmentModification("MOD00002", "MANUAL_DURATION_CHANGE", NOW, "Mod", null,
            "", 3_600_000L, null, null));

        assertThat(delivered(List.of(toggled)).getFirst().modifications())
            .extracting(SimplePunishmentView.Modification::type)
            .containsExactly("MANUAL_DURATION_CHANGE");
    }

    @Test
    void syncReportsTheChatMuteFirstAndTheVoiceMuteApart() {
        givenTypes();
        Punishment voice = mute("VOICE001", VOICE_TYPE, 900);
        Punishment chat = mute("CHAT0001", CHAT_TYPE, 60);
        chat.data().setVoiceMute(false);

        SyncInForceView inForce = sync(List.of(voice, chat));

        assertThat(inForce.mutes())
            .extracting(SimplePunishmentView::id, SimplePunishmentView::channels)
            .containsExactly(tuple("CHAT0001", new MuteChannels(true, false)), tuple("VOICE001", new MuteChannels(false, true)));
    }

    @Test
    void syncReportsAVoiceOnlyMuteWithoutTheChatChannel() {
        givenTypes();
        Punishment voice = mute("VOICE001", VOICE_TYPE, 60);

        SyncInForceView inForce = sync(List.of(voice));

        assertThat(inForce.mutes())
            .extracting(SimplePunishmentView::id, SimplePunishmentView::channels)
            .containsExactly(tuple("VOICE001", new MuteChannels(false, true)));
        assertThat(SimplePunishmentProto.of(inForce.mutes().getFirst()).getMutesChat()).isFalse();
    }

    @Test
    void aVoiceOnlyMuteWhileVoiceMutesAreOffIsNotPushedSoItWaitsUnstartedAsForAnOfflinePlayer() {
        givenTypes();
        when(issuers.resolveForPunishments(any(), any())).thenReturn(Map.of());
        Punishment voice = mute("VOICE001", VOICE_TYPE, 60);
        PunishmentRealtimePublisher publisher = publisher(new MuteChannelRules(calculator, () -> false));
        PunishmentRecord record = new PunishmentRecord(PLAYER_ID, PLAYER.toString(), "Steve", voice, 1);

        publisher.punishmentIssued(server, record);
        publisher.punishmentsTookEffect(server, List.of(record));

        verify(realtime, never()).pushPunishments(any(), any(), any());
        verify(realtime).pushStaffNotifications(any(), any());
    }

    @Test
    void aVoiceOnlyMuteWhileVoiceMutesAreOnIsPushedWithVoiceOnly() {
        givenTypes();
        when(issuers.resolveForPunishments(any(), any())).thenReturn(Map.of());
        Punishment voice = mute("VOICE001", VOICE_TYPE, 60);

        publisher(TestMuteChannelRules.enforcing(calculator)).punishmentIssued(server,
            new PunishmentRecord(PLAYER_ID, PLAYER.toString(), "Steve", voice, 1));

        ArgumentCaptor<List<SyncPendingPunishment>> pushed = ArgumentCaptor.captor();
        verify(realtime).pushPunishments(any(), pushed.capture(), any());
        SimplePunishment wire = pushed.getValue().getFirst().getPunishment();
        assertThat(wire.getMutesChat()).isFalse();
        assertThat(wire.getMutesVoice()).isTrue();
    }

    @Test
    void aBanCarriesNoMuteChannels() {
        givenTypes();
        Punishment ban = new Punishment("BAN00001", 2, "Mod", null, PunishmentIssuerKind.STAFF, NOW, NOW, new ArrayList<>(),
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
            new HashMap<>(Map.of(PunishmentData.ENFORCEMENT_CATEGORY, "BAN")));

        SimplePunishment wire = SimplePunishmentProto.of(delivered(List.of(ban)).getFirst());

        assertThat(wire.hasMutesChat()).isFalse();
        assertThat(wire.getMutesVoice()).isFalse();
    }

    @Test
    void aVoiceTogglePushesOnlyTheChangedMuteWithTheChannelsItNowCovers() {
        givenTypes();
        Punishment chat = mute("CHAT0001", CHAT_TYPE, 900);
        chat.data().setVoiceMute(false);

        publisher(TestMuteChannelRules.enforcing(calculator)).muteChannelsChanged(server,
            new PunishmentRecord(PLAYER_ID, PLAYER.toString(), "Steve", chat, 1));

        ArgumentCaptor<SyncMuteChannels> pushed = ArgumentCaptor.captor();
        verify(realtime).pushMuteChannels(any(), pushed.capture());
        assertThat(pushed.getValue().getMinecraftUuid()).isEqualTo(PLAYER.toString());
        assertThat(pushed.getValue().getPunishmentId()).isEqualTo("CHAT0001");
        assertThat(pushed.getValue().getMutesChat()).isTrue();
        assertThat(pushed.getValue().getMutesVoice()).isFalse();
    }

    private PunishmentRealtimePublisher publisher(MuteChannelRules rules) {
        return new PunishmentRealtimePublisher(realtime, new SyncProtoFactory(), types, calculator, issuers,
            new StaffNotices(clock, mock(PublicUrls.class), calculator), rules);
    }

    private List<SimplePunishmentView> delivered(List<Punishment> enforced) {
        return new DeliveredPunishments(calculator, types, mock(IssuerNameResolver.class),
            TestMuteChannelRules.enforcing(calculator)).of(server, enforced);
    }

    private SyncInForceView sync(List<Punishment> enforced) {
        Player player = Player.builder().id(PLAYER_ID).minecraftUuid(PLAYER)
            .usernames(new ArrayList<>(List.of(new UsernameEntry("Steve", NOW)))).build();
        when(players.findByMinecraftUuids(any())).thenReturn(List.of(player));
        when(punishments.findSyncRelevant(any(), any(), any())).thenReturn(Map.of(PLAYER_ID, enforced));
        MinecraftSyncService service = new MinecraftSyncService(new ImmediateUnitOfWork(), clock, players, punishments,
            mock(StaffRepository.class), calculator, types, mock(PunishmentPromotion.class),
            mock(IssuerNameResolver.class), mock(SyncStaffEventService.class), mock(SyncActiveStaffService.class),
            mock(PublicUrls.class), new PlayerNotificationLinks(mock(PublicUrls.class)),
            new PlayerPresence(new ImmediateUnitOfWork(), players, mock(RealtimeEventPublisher.class)),
            TestMuteChannelRules.enforcing(calculator));
        SyncResult result = service.sync(server, NOW.minusSeconds(5).toString(),
            List.of(new OnlinePlayerInput(PLAYER.toString(), "Steve", null)), "lobby");
        return result.data().inForce().getFirst();
    }

    private void givenTypes() {
        when(types.getPunishmentTypes(server)).thenReturn(List.of(
            PunishmentType.builder().ordinal(CHAT_TYPE).name("Chat Abuse").category("Social").durations(muteDurations()).build(),
            PunishmentType.builder().ordinal(VOICE_TYPE).name("Voice Abuse").category("Social").durations(muteDurations())
                .voiceScope(VoiceScope.VOICE).build()));
    }

    private static PunishmentDurations muteDurations() {
        DurationDetail day = new DurationDetail(1, "days", "mute");
        OffenseLevelDurations mutes = new OffenseLevelDurations(day, day, day);
        return new PunishmentDurations(mutes, mutes, mutes);
    }

    private static Punishment mute(String id, int ordinal, long issuedSecondsAgo) {
        Instant issued = NOW.minusSeconds(issuedSecondsAgo);
        return new Punishment(id, ordinal, "Mod", null, PunishmentIssuerKind.STAFF, issued, issued, new ArrayList<>(),
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
            new HashMap<>(Map.of(PunishmentData.ENFORCEMENT_CATEGORY, "MUTE")));
    }
}
