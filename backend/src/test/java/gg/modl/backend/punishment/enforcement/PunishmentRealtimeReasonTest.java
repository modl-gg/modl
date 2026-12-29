package gg.modl.backend.punishment.enforcement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.sync.StaffNotices;
import gg.modl.backend.player.sync.SyncProtoFactory;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentData;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.SyncModifiedPunishment;
import gg.modl.proto.modl.v1.SyncPendingPunishment;
import gg.modl.proto.modl.v1.SyncPunishmentOutcome;
import gg.modl.proto.modl.v1.SyncPunishmentWithModifications;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

class PunishmentRealtimeReasonTest {
    private static final Instant NOW = Instant.parse("2026-06-15T12:00:00Z");
    private static final int MANUAL_BAN = 2;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final Server server = TestServers.server("server", "admin@example.com");
    private final RealtimeEventPublisher events = mock(RealtimeEventPublisher.class);
    private final PunishmentTypeService types = mock(PunishmentTypeService.class);
    private final PlayerStatusCalculator calculator =
        new PlayerStatusCalculator(types, mock(OffenderThresholdSettingsService.class), clock);
    private final PunishmentRealtimePublisher publisher = new PunishmentRealtimePublisher(events, new SyncProtoFactory(), types,
        calculator, mock(IssuerNameResolver.class), new StaffNotices(clock, mock(PublicUrls.class), calculator),
        TestMuteChannelRules.enforcing(calculator));

    @ParameterizedTest
    @CsvSource({"2, reported by Alex", "10, Please change your username"})
    void aPushCarriesOnlyTheReasonMeantForThePlayer(int ordinal, String shown) {
        List<PunishmentType> configured = List.of(PunishmentType.builder()
            .ordinal(ordinal).name("Type").category("Social").playerDescription("Please change your username").build());
        when(types.getPunishmentTypes(server)).thenReturn(configured);

        publisher.punishmentIssued(server, record(punishment(ordinal, Map.of(PunishmentData.REASON, "reported by Alex"))));

        ArgumentCaptor<List<SyncPendingPunishment>> pushed = ArgumentCaptor.captor();
        verify(events).pushPunishments(any(), pushed.capture(), any());
        assertThat(pushed.getValue().getFirst().getPunishment().getDescription()).isEqualTo(shown);
    }

    @Test
    void aChangePushCarriesTheOutcomeThePanelComputed() {
        Punishment shortened = punishment(MANUAL_BAN, Map.of(PunishmentData.DURATION, Duration.ofDays(7).toMillis()));
        shortened.getModifications().add(modification(PunishmentModificationType.MANUAL_DURATION_CHANGE,
            Duration.ofHours(1).toMillis()));
        Punishment permanent = punishment(MANUAL_BAN, Map.of());

        assertThat(outcomeOf(shortened)).isEqualTo(SyncPunishmentOutcome.newBuilder()
            .setExpiration(NOW.plus(Duration.ofHours(1)).toEpochMilli()).build());
        assertThat(outcomeOf(permanent)).isEqualTo(SyncPunishmentOutcome.getDefaultInstance());
    }

    @Test
    void anEndingPushSaysThatThePunishmentEnded() {
        Punishment pardoned = punishment(MANUAL_BAN, Map.of());
        pardoned.getModifications().add(modification(PunishmentModificationType.MANUAL_PARDON, null));

        assertThat(outcomeOf(pardoned).getEnded()).isTrue();
    }

    private SyncPunishmentOutcome outcomeOf(Punishment modified) {
        clearInvocations(events);
        publisher.punishmentModified(server, record(modified));
        ArgumentCaptor<List<SyncModifiedPunishment>> pushed = ArgumentCaptor.captor();
        verify(events).pushPunishments(any(), any(), pushed.capture());
        SyncPunishmentWithModifications sent = pushed.getValue().getFirst().getPunishment();
        assertThat(sent.hasOutcome()).isTrue();
        return sent.getOutcome();
    }

    private static PunishmentModification modification(PunishmentModificationType type, @Nullable Long effectiveDuration) {
        return new PunishmentModification("MOD00001", type.name(), NOW, "Mod", null, "", effectiveDuration, null, null);
    }

    private static PunishmentRecord record(Punishment punishment) {
        return new PunishmentRecord("player", "11111111-2222-3333-4444-555555555555", "Steve", punishment, 1);
    }

    private static Punishment punishment(int ordinal, Map<String, Object> data) {
        return new Punishment("PUNISH01", ordinal, "Mod", null, PunishmentIssuerKind.STAFF, NOW, NOW,
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new HashMap<>(data));
    }
}
