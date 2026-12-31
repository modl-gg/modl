package gg.modl.backend.punishment.service;

import static gg.modl.backend.punishment.repository.PunishmentStore.BAN;
import static gg.modl.backend.punishment.repository.PunishmentStore.KICK;
import static gg.modl.backend.punishment.service.LifecycleHarness.NOW;
import static gg.modl.backend.punishment.service.LifecycleHarness.PLAYER_ID;
import static gg.modl.backend.punishment.service.LifecycleHarness.PLAYER_UUID;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.CHAT_MUTE;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.CONFIGURED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.appeal.settings.AppealSettings;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentData;
import gg.modl.backend.punishment.data.PunishmentEvidence;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentStatus;
import gg.modl.backend.punishment.dto.response.AppealEligibility;
import gg.modl.backend.punishment.dto.response.AppealInfoView;
import gg.modl.backend.punishment.dto.response.PunishmentPreviewView;
import gg.modl.backend.punishment.dto.response.PunishmentResponse;
import gg.modl.backend.punishment.dto.response.PunishmentView;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.repository.PunishmentSearchRow;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.TicketSummary;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PunishmentQueryServiceTest {
    private final Server server = TestServers.server("server", "admin@example.com");
    private final LifecycleHarness harness = new LifecycleHarness();
    private final PunishmentQueries queries = new PunishmentQueries(harness);
    private final PunishmentQueryService service = queries.service;

    @Test
    void publicAppealEligibilityReturnsPlayerUuidAndLatestExistingAppealDetails() {
        harness.store(ban("PUNISH01", NOW.minusSeconds(60)));
        when(harness.types.types().isAppealable(server, BAN)).thenReturn(true);
        TicketSummary older = appeal("APPEAL-111111", NOW.minusSeconds(40), AppealWorkflowStatus.OPEN);
        TicketSummary latest = appeal("APPEAL-222222", NOW.minusSeconds(20), AppealWorkflowStatus.REJECTED);
        when(queries.tickets.findAppealSummariesByPunishmentId("PUNISH01")).thenReturn(List.of(older, latest));

        AppealEligibility result = service.getPublicPunishmentWithAppealEligibility(server, "PUNISH01").orElseThrow();

        assertThat(result).isInstanceOfSatisfying(AppealEligibility.Eligible.class, eligible -> {
            assertThat(eligible.info().playerUuid()).isEqualTo(PLAYER_UUID.toString());
            assertThat(eligible.info().existingAppeal()).isEqualTo(Map.of(
                "id", "APPEAL-222222",
                "submittedDate", latest.getCreatedAt(),
                "status", "open",
                "appealWorkflowStatus", "rejected",
                "locked", false));
        });
    }

    @Test
    void theServerDecidesWhetherAnotherAppealIsPossible() {
        harness.store(ban("PUNISH01", NOW.minusSeconds(60)));
        when(harness.types.types().isAppealable(server, BAN)).thenReturn(true);
        assertThat(appealInfo().canAppeal()).isTrue();
        assertThat(appealInfo().codeRequired()).isTrue();

        when(queries.tickets.findAppealSummariesByPunishmentId("PUNISH01"))
            .thenReturn(List.of(appeal("APPEAL-111111", NOW.minusSeconds(40), AppealWorkflowStatus.REJECTED)));
        assertThat(appealInfo().canAppeal()).isFalse();
        queries.appealSettings.setAppealsPerPunishment(2);
        assertThat(appealInfo().canAppeal()).isTrue();
        assertThat(appealInfo().existingAppeal()).containsEntry("id", "APPEAL-111111");

        when(queries.tickets.findAppealSummariesByPunishmentId("PUNISH01"))
            .thenReturn(List.of(appeal("APPEAL-111111", NOW.minusSeconds(40), AppealWorkflowStatus.OPEN)));
        queries.appealSettings.setAppealsPerPunishment(AppealSettings.UNLIMITED);
        assertThat(appealInfo().canAppeal()).isFalse();

        when(queries.tickets.findAppealSummariesByPunishmentId("PUNISH01")).thenReturn(List.of());
        when(harness.types.types().isAppealable(server, BAN)).thenReturn(false);
        assertThat(appealInfo().canAppeal()).isFalse();
    }

    @Test
    void aHiddenAppealCountsButIsNotHandedOut() {
        harness.store(ban("PUNISH01", NOW.minusSeconds(60)));
        when(harness.types.types().isAppealable(server, BAN)).thenReturn(true);
        TicketSummary hidden = mock(TicketSummary.class);
        when(hidden.isHidden()).thenReturn(true);
        when(hidden.getAppealWorkflowStatus()).thenReturn(AppealWorkflowStatus.CLOSED);
        when(queries.tickets.findAppealSummariesByPunishmentId("PUNISH01")).thenReturn(List.of(hidden));

        assertThat(appealInfo().canAppeal()).isFalse();
        assertThat(appealInfo().existingAppeal()).isNull();
    }

    private AppealInfoView appealInfo() {
        AppealEligibility result = service.getPublicPunishmentWithAppealEligibility(server, "PUNISH01").orElseThrow();
        return ((AppealEligibility.Eligible) result).info();
    }

    @Test
    void anImportedPunishmentIsFoundForAnAppealByItsLowerCaseId() {
        harness.store(ban("litebans-ban-12", NOW.minusSeconds(60)));

        AppealEligibility result = service.getPublicPunishmentWithAppealEligibility(server, "litebans-ban-12").orElseThrow();

        assertThat(result).isInstanceOfSatisfying(AppealEligibility.Eligible.class,
            eligible -> assertThat(eligible.info().id()).isEqualTo("litebans-ban-12"));
    }

    @Test
    void aGeneratedPunishmentIdTypedInLowerCaseFindsThePunishmentAndItsAppeal() {
        harness.store(ban("PUNISHED", NOW.minusSeconds(60)));
        TicketSummary appeal = appeal("APPEAL-111111", NOW.minusSeconds(40), AppealWorkflowStatus.OPEN);
        when(queries.tickets.findAppealSummariesByPunishmentId("PUNISHED")).thenReturn(List.of(appeal));

        AppealEligibility result = service.getPublicPunishmentWithAppealEligibility(server, "punished").orElseThrow();

        assertThat(result).isInstanceOfSatisfying(AppealEligibility.Eligible.class, eligible -> {
            assertThat(eligible.info().id()).isEqualTo("PUNISHED");
            assertThat(eligible.info().existingAppeal()).containsEntry("id", "APPEAL-111111");
        });
    }

    @Test
    void anUnknownPunishmentIdFindsNothingForAnAppeal() {
        harness.store(ban("PUNISHED", NOW.minusSeconds(60)));

        assertThat(service.getPublicPunishmentWithAppealEligibility(server, "unknown1")).isEmpty();
    }

    @Test
    void theMinecraftDetailCarriesTheServerComputedAccountState() {
        Instant twoHoursAgo = NOW.minus(Duration.ofHours(2));
        Punishment expiredBan = ban("EXPIRED1", twoHoursAgo);
        expiredBan.data().setDuration(60_000L);
        Punishment runningBan = ban("RUNNING1", NOW.minus(Duration.ofMinutes(1)));
        runningBan.data().setDuration(Duration.ofHours(1).toMillis());
        harness.store(expiredBan);
        harness.store(runningBan);
        harness.store(punishment("KICKED01", KICK, twoHoursAgo));

        PunishmentView expired = service.getMinecraftPunishmentById(server, "EXPIRED1").orElseThrow();

        assertThat(expired.standing().active()).isFalse();
        assertThat(expired.standing().expires()).isEqualTo(twoHoursAgo.plusMillis(60_000L));
        assertThat(service.getMinecraftPunishmentById(server, "RUNNING1").orElseThrow().standing().active()).isTrue();
        assertThat(service.getMinecraftPunishmentById(server, "KICKED01").orElseThrow().standing().active()).isFalse();
    }

    @Test
    void aQueuedPunishmentTellsThePanelItHasNotStartedAlthoughItsStatusDoesNotSaySo() {
        Punishment queued = ban("QUEUED01", NOW.minus(Duration.ofHours(1)));
        queued.data().setStatus(PunishmentStatus.UNSTARTED);
        harness.store(queued);
        harness.store(ban("RUNNING1", NOW.minus(Duration.ofHours(1))));

        PunishmentResponse queuedResponse = service.getPunishmentById(server, "QUEUED01");

        assertThat(queuedResponse.unstarted()).isTrue();
        assertThat(queuedResponse.status()).isNotEqualTo(PunishmentStatus.UNSTARTED);
        assertThat(service.getPunishmentById(server, "RUNNING1").unstarted()).isFalse();
    }

    @Test
    void thePanelPunishmentTellsWhetherItWasIssuedSilently() {
        Punishment silent = ban("SILENT01", NOW);
        silent.replaceData(new HashMap<>(Map.of(PunishmentData.SILENT, true)));
        Punishment announced = ban("PUBLIC01", NOW);
        announced.replaceData(new HashMap<>(Map.of(PunishmentData.SILENT, false)));
        harness.store(silent);
        harness.store(announced);
        harness.store(ban("UNMARKED", NOW));

        assertThat(service.getPunishmentById(server, "SILENT01").silent()).isTrue();
        assertThat(service.getPunishmentById(server, "PUBLIC01").silent()).isFalse();
        assertThat(service.getPunishmentById(server, "UNMARKED").silent()).isFalse();
    }

    @Test
    void theMinecraftDetailCarriesAbsoluteLinksToUploadedEvidence() {
        Punishment ban = ban("EVIDENCE", NOW);
        String uploaded = StoredObjectRoute.of("modl_instance/evidence/EVIDENCE/clip.png");
        String external = "https://videos.example.org/clip";
        ban.setEvidence(new ArrayList<>(List.of(
            new PunishmentEvidence(null, uploaded, "file", "Console", null, NOW, "clip.png", "image/png", 10L),
            new PunishmentEvidence(null, external, "url", "Console", null, NOW, null, null, null))));
        harness.store(ban);

        PunishmentView view = service.getMinecraftPunishmentById(server, "EVIDENCE").orElseThrow();

        assertThat(view.evidence().get(0).url()).isEqualTo(PunishmentQueries.PANEL + uploaded);
        assertThat(view.evidence().get(1).url()).isEqualTo(external);
    }

    @Test
    void anUploadTokenBelongsToThePlayerAndTheStaffMember() {
        harness.store(ban("PUNISH01", NOW));
        when(queries.uploadTokens.createToken(server, "PUNISH01", PLAYER_UUID.toString(), null, "staff-1")).thenReturn("token");

        assertThat(service.createEvidenceUploadToken(server, "PUNISH01", "Mod", "staff-1")).contains("token");
        assertThat(service.createEvidenceUploadToken(server, "UNKNOWN1", "Mod", "staff-1")).isEmpty();
    }

    @Test
    void aPunishmentWithAnUnknownIssuerIsFoundAsUnknownAndNotAsConsole() {
        PunishmentSearchRow imported = new PunishmentSearchRow("IMPORTED", "Steve", BAN, PunishmentIssuerKind.UNKNOWN, null, null,
            "Cheating", Instant.EPOCH, Instant.MAX);
        when(harness.punishments.findRecentSearchRows(anyInt())).thenReturn(List.of(imported));

        assertThat(service.searchPunishments(server, "console", false)).isEmpty();
        assertThat(service.searchPunishments(server, "unknown", false)).hasSize(1);
    }

    @Test
    void previewPunishmentLowercasesUuidBeforeQueryingPlayerRepository() {
        service.previewPunishment(server, "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE", KICK);

        verify(harness.players).findByMinecraftUuid("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    }

    @ParameterizedTest
    @ValueSource(ints = {CONFIGURED, CHAT_MUTE, BAN})
    void thePreviewedPointsAreTheOnesThePunishmentCountsOnceIssued(int ordinal) {
        Punishment earlierBan = counting("EARLIER1", CONFIGURED, "low");
        Punishment earlierMute = counting("EARLIER2", CHAT_MUTE, "severe");
        when(harness.punishments.findByPlayer(PLAYER_ID)).thenReturn(List.of(earlierBan, earlierMute));

        PunishmentPreviewView preview = service.previewPunishment(server, PLAYER_UUID.toString(), ordinal);

        for (PunishmentPreviewView.Severity previewed : List.of(preview.lenient(), preview.regular(), preview.aggravated())) {
            PlayerStatusCalculator.PlayerStatus afterwards = harness.statusCalculator.calculateStatus(server,
                List.of(earlierBan, earlierMute, counting("ISSUED01", ordinal, previewed.severity())));
            assertThat(previewed.newGameplayPoints()).isEqualTo(afterwards.gameplayPoints());
            assertThat(previewed.newSocialPoints()).isEqualTo(afterwards.socialPoints());
            assertThat(previewed.newGameplayStatus()).isEqualTo(afterwards.gameplay().displayName());
            assertThat(previewed.newSocialStatus()).isEqualTo(afterwards.social().displayName());
        }
    }

    @ParameterizedTest
    @CsvSource({CONFIGURED + ", 10, 0", CHAT_MUTE + ", 0, 3", BAN + ", 0, 0"})
    void aTypeAddsPointsOnlyToItsOwnCategory(int ordinal, int gameplay, int social) {
        PunishmentPreviewView.Severity severe =
            service.previewPunishment(server, PLAYER_UUID.toString(), ordinal).aggravated();

        assertThat(severe.points()).isEqualTo(gameplay + social);
        assertThat(severe.newGameplayPoints()).isEqualTo(gameplay);
        assertThat(severe.newSocialPoints()).isEqualTo(social);
    }

    @Test
    void searchFindsAnOldBanByItsExactIdAndByItsPlayerName() {
        PunishmentSearchRow oldBan = new PunishmentSearchRow("OLDBANAA", "Steve", BAN, PunishmentIssuerKind.CONSOLE, "Console", null,
            "Cheating", Instant.EPOCH, Instant.MAX);
        when(harness.punishments.findSearchRow("OLDBANAA")).thenReturn(Optional.of(oldBan));
        when(harness.players.findByUsernameIgnoreCase("steve")).thenReturn(Optional.of(harness.player));
        when(harness.punishments.findSearchRowsOfPlayer(PLAYER_ID)).thenReturn(List.of(oldBan));

        for (String query : List.of("OLDBANAA", "steve")) {
            assertThat(service.searchPunishments(server, query, true)).singleElement().satisfies(result -> {
                assertThat(result.id()).isEqualTo("OLDBANAA");
                assertThat(result.playerName()).isEqualTo("Steve");
                assertThat(result.status()).isEqualTo("Active");
            });
        }
    }

    private static TicketSummary appeal(String id, Instant createdAt, AppealWorkflowStatus workflowStatus) {
        return TicketSummary.builder().id(id).createdAt(createdAt).status(TicketStatus.OPEN).appealWorkflowStatus(workflowStatus)
            .build();
    }

    private static Punishment counting(String id, int ordinal, String severity) {
        Punishment punishment = punishment(id, ordinal, NOW.minusSeconds(60));
        punishment.replaceData(new HashMap<>(Map.of(PunishmentData.SEVERITY, severity)));
        return punishment;
    }

    private static Punishment ban(String id, Instant startedAt) {
        Punishment ban = punishment(id, BAN, startedAt);
        ban.data().setDuration(Duration.ofDays(7).toMillis());
        return ban;
    }

    private static Punishment punishment(String id, int ordinal, Instant startedAt) {
        return new Punishment(id, ordinal, "Mod", null, PunishmentIssuerKind.STAFF, startedAt, startedAt,
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new HashMap<>());
    }
}
