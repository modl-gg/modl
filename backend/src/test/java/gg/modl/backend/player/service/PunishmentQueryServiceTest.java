package gg.modl.backend.player.service;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.data.punishment.PunishmentEvidence;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.support.TestServers;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentData;
import gg.modl.backend.player.data.punishment.PunishmentStatus;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.dto.response.AppealEligibility;
import gg.modl.backend.player.dto.response.AppealInfoView;
import gg.modl.backend.player.dto.response.PunishmentResponse;
import gg.modl.backend.player.dto.response.PunishmentSearchResult;
import gg.modl.backend.player.dto.response.PunishmentView;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.player.repository.PunishmentSearchRow;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.service.OffenderThresholdSettingsService;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.storage.service.EvidenceUploadTokenService;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PunishmentQueryServiceTest {
    private static final String PANEL = "https://panel.example.com";

    @Test
    void publicAppealEligibilityReturnsPlayerUuidAndLatestExistingAppealDetails() {
        PlayerRepository playerRepository = mock(PlayerRepository.class);
        PunishmentRepository punishmentRepository = mock(PunishmentRepository.class);
        PlayerStatusCalculator statusCalculator = mock(PlayerStatusCalculator.class);
        PunishmentTypeService punishmentTypeService = mock(PunishmentTypeService.class);
        TicketRepository ticketRepository = mock(TicketRepository.class);
        PunishmentQueryService service = new PunishmentQueryService(
            Clock.systemUTC(),
            playerRepository,
            punishmentRepository,
            statusCalculator,
            punishmentTypeService,
            mock(OffenderThresholdSettingsService.class),
            mock(EvidenceUploadTokenService.class),
            mock(IssuerNameResolver.class),
            ticketRepository,
            new StoredMediaLinks(mock(ObjectStorage.class)),
            punishmentViews(statusCalculator), TestMuteChannelRules.enforcing(statusCalculator)
        );
        Server server = TestServers.server("server", "admin@example.com");
        UUID playerUuid = UUID.randomUUID();
        Instant issued = Instant.ofEpochMilli(1_700_000_000_000L);
        Instant started = Instant.ofEpochMilli(1_700_000_001_000L);
        Punishment punishment = new Punishment();
        punishment.setId("punishment-1");
        punishment.setTypeOrdinal(2);
        punishment.setIssued(issued);
        punishment.setStarted(started);
        punishment.setModifications(new ArrayList<>());
        punishment.setNotes(new ArrayList<>());
        punishment.setEvidence(new ArrayList<>());
        punishment.setAttachedTicketIds(new ArrayList<>());
        punishment.replaceData(Map.of());
        Ticket olderAppeal = Ticket.builder()
            .id("APPEAL-111111")
            .created(Instant.ofEpochMilli(1_700_000_002_000L))
            .status(TicketStatus.OPEN)
            .appealWorkflowStatus(AppealWorkflowStatus.OPEN)
            .build();
        Ticket latestAppeal = Ticket.builder()
            .id("APPEAL-222222")
            .created(Instant.ofEpochMilli(1_700_000_003_000L))
            .status(TicketStatus.OPEN)
            .appealWorkflowStatus(AppealWorkflowStatus.REJECTED)
            .build();
        PunishmentType punishmentType = new PunishmentType();

        when(punishmentRepository.findById("punishment-1")).thenReturn(Optional.of(
            new PunishmentRecord("player0000000001", playerUuid.toString(), "Steve", punishment, 0)));
        when(statusCalculator.getEffectiveCategory(punishment)).thenReturn(ResolvedCategory.BAN);
        when(statusCalculator.isPunishmentActive(punishment)).thenReturn(true);
        when(statusCalculator.getEffectiveExpiry(punishment)).thenReturn(null);
        when(punishmentTypeService.getPunishmentTypeName(server, 2)).thenReturn("Ban");
        when(punishmentTypeService.isAppealable(server, 2)).thenReturn(true);
        when(punishmentTypeService.getPunishmentTypeByOrdinal(server, 2)).thenReturn(Optional.of(punishmentType));
        when(ticketRepository.findAppealsByPunishmentId("punishment-1")).thenReturn(List.of(olderAppeal, latestAppeal));

        AppealEligibility result = service.getPublicPunishmentWithAppealEligibility(server, "punishment-1").orElseThrow();

        assertTrue(result instanceof AppealEligibility.Eligible);
        AppealInfoView info = ((AppealEligibility.Eligible) result).info();
        assertEquals(playerUuid.toString(), info.playerUuid());
        assertTrue(info.existingAppeal() != null);
        Map<String, Object> existingAppeal = info.existingAppeal();
        assertEquals("APPEAL-222222", existingAppeal.get("id"));
        assertEquals(latestAppeal.getCreated(), existingAppeal.get("submittedDate"));
        assertEquals("open", existingAppeal.get("status"));
        assertEquals("rejected", existingAppeal.get("appealWorkflowStatus"));
        assertEquals(false, existingAppeal.get("locked"));
    }

    @Test
    void theMinecraftDetailCarriesTheServerComputedAccountState() {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        PunishmentRepository punishmentRepository = mock(PunishmentRepository.class);
        PunishmentTypeService punishmentTypeService = mock(PunishmentTypeService.class);
        PlayerStatusCalculator statusCalculator = new PlayerStatusCalculator(punishmentTypeService,
            mock(OffenderThresholdSettingsService.class), Clock.fixed(now, ZoneOffset.UTC));
        PunishmentQueryService service = new PunishmentQueryService(
            Clock.fixed(now, ZoneOffset.UTC),
            mock(PlayerRepository.class),
            punishmentRepository,
            statusCalculator,
            punishmentTypeService,
            mock(OffenderThresholdSettingsService.class),
            mock(EvidenceUploadTokenService.class),
            mock(IssuerNameResolver.class),
            mock(TicketRepository.class),
            new StoredMediaLinks(mock(ObjectStorage.class)),
            punishmentViews(statusCalculator), TestMuteChannelRules.enforcing(statusCalculator)
        );
        Server server = TestServers.server("server", "admin@example.com");
        Punishment expiredBan = detailPunishment("EXPIRED1", 2, now.minus(Duration.ofHours(2)));
        expiredBan.data().setDuration(60_000L);
        Punishment runningBan = detailPunishment("RUNNING1", 2, now.minus(Duration.ofMinutes(1)));
        runningBan.data().setDuration(Duration.ofHours(1).toMillis());
        Punishment kick = detailPunishment("KICKED01", Punishment.KICK_TYPE_ORDINAL, now.minus(Duration.ofHours(2)));
        for (Punishment punishment : List.of(expiredBan, runningBan, kick)) {
            when(punishmentRepository.findById(punishment.getId())).thenReturn(Optional.of(
                new PunishmentRecord("player0000000001", UUID.randomUUID().toString(), "Steve", punishment, 0)));
        }

        PunishmentView expired = service.getMinecraftPunishmentById(server, "EXPIRED1").orElseThrow();
        PunishmentView running = service.getMinecraftPunishmentById(server, "RUNNING1").orElseThrow();
        PunishmentView kicked = service.getMinecraftPunishmentById(server, "KICKED01").orElseThrow();

        assertEquals(false, expired.standing().active());
        assertEquals(now.minus(Duration.ofHours(2)).plusMillis(60_000L), expired.standing().expires());
        assertEquals(true, running.standing().active());
        assertEquals(false, kicked.standing().active());
    }

    @Test
    void aQueuedPunishmentTellsThePanelItHasNotStartedAlthoughItsStatusDoesNotSaySo() {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        PunishmentRepository punishmentRepository = mock(PunishmentRepository.class);
        PunishmentTypeService punishmentTypeService = mock(PunishmentTypeService.class);
        PlayerStatusCalculator statusCalculator = new PlayerStatusCalculator(punishmentTypeService,
            mock(OffenderThresholdSettingsService.class), Clock.fixed(now, ZoneOffset.UTC));
        PunishmentQueryService service = new PunishmentQueryService(
            Clock.fixed(now, ZoneOffset.UTC),
            mock(PlayerRepository.class),
            punishmentRepository,
            statusCalculator,
            punishmentTypeService,
            mock(OffenderThresholdSettingsService.class),
            mock(EvidenceUploadTokenService.class),
            mock(IssuerNameResolver.class),
            mock(TicketRepository.class),
            new StoredMediaLinks(mock(ObjectStorage.class)),
            punishmentViews(statusCalculator), TestMuteChannelRules.enforcing(statusCalculator)
        );
        Server server = TestServers.server("server", "admin@example.com");
        Punishment queued = detailPunishment("QUEUED01", 2, now.minus(Duration.ofHours(1)));
        queued.data().setDuration(Duration.ofDays(7).toMillis());
        queued.data().setStatus(PunishmentStatus.UNSTARTED);
        Punishment running = detailPunishment("RUNNING1", 2, now.minus(Duration.ofHours(1)));
        running.data().setDuration(Duration.ofDays(7).toMillis());
        for (Punishment punishment : List.of(queued, running)) {
            when(punishmentRepository.findById(punishment.getId())).thenReturn(Optional.of(
                new PunishmentRecord("player0000000001", UUID.randomUUID().toString(), "Steve", punishment, 0)));
        }

        PunishmentResponse queuedResponse = service.getPunishmentById(server, "QUEUED01");
        PunishmentResponse runningResponse = service.getPunishmentById(server, "RUNNING1");

        assertTrue(queuedResponse.unstarted());
        assertNotEquals(PunishmentStatus.UNSTARTED, queuedResponse.status());
        assertFalse(runningResponse.unstarted());
    }

    @Test
    void thePanelPunishmentTellsWhetherItWasIssuedSilently() {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        PunishmentRepository punishmentRepository = mock(PunishmentRepository.class);
        PunishmentTypeService punishmentTypeService = mock(PunishmentTypeService.class);
        PlayerStatusCalculator statusCalculator = new PlayerStatusCalculator(punishmentTypeService,
            mock(OffenderThresholdSettingsService.class), Clock.fixed(now, ZoneOffset.UTC));
        PunishmentQueryService service = new PunishmentQueryService(
            Clock.fixed(now, ZoneOffset.UTC),
            mock(PlayerRepository.class),
            punishmentRepository,
            statusCalculator,
            punishmentTypeService,
            mock(OffenderThresholdSettingsService.class),
            mock(EvidenceUploadTokenService.class),
            mock(IssuerNameResolver.class),
            mock(TicketRepository.class),
            new StoredMediaLinks(mock(ObjectStorage.class)),
            punishmentViews(statusCalculator), TestMuteChannelRules.enforcing(statusCalculator)
        );
        Server server = TestServers.server("server", "admin@example.com");
        Punishment silent = detailPunishment("SILENT01", 2, now.minus(Duration.ofHours(1)));
        silent.replaceData(new HashMap<>(Map.of(PunishmentData.SILENT, true)));
        Punishment announced = detailPunishment("PUBLIC01", 2, now.minus(Duration.ofHours(1)));
        announced.replaceData(new HashMap<>(Map.of(PunishmentData.SILENT, false)));
        Punishment unmarked = detailPunishment("UNMARKED", 2, now.minus(Duration.ofHours(1)));
        for (Punishment punishment : List.of(silent, announced, unmarked)) {
            when(punishmentRepository.findById(punishment.getId())).thenReturn(Optional.of(
                new PunishmentRecord("player0000000001", UUID.randomUUID().toString(), "Steve", punishment, 0)));
        }

        assertTrue(service.getPunishmentById(server, "SILENT01").silent());
        assertFalse(service.getPunishmentById(server, "PUBLIC01").silent());
        assertFalse(service.getPunishmentById(server, "UNMARKED").silent());
    }

    @Test
    void theMinecraftDetailCarriesAbsoluteLinksToUploadedEvidence() {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        PunishmentRepository punishmentRepository = mock(PunishmentRepository.class);
        PunishmentTypeService punishmentTypeService = mock(PunishmentTypeService.class);
        PlayerStatusCalculator statusCalculator = new PlayerStatusCalculator(punishmentTypeService,
            mock(OffenderThresholdSettingsService.class), Clock.fixed(now, ZoneOffset.UTC));
        PunishmentQueryService service = new PunishmentQueryService(
            Clock.fixed(now, ZoneOffset.UTC),
            mock(PlayerRepository.class),
            punishmentRepository,
            statusCalculator,
            punishmentTypeService,
            mock(OffenderThresholdSettingsService.class),
            mock(EvidenceUploadTokenService.class),
            mock(IssuerNameResolver.class),
            mock(TicketRepository.class),
            new StoredMediaLinks(mock(ObjectStorage.class)),
            punishmentViews(statusCalculator), TestMuteChannelRules.enforcing(statusCalculator)
        );
        Punishment ban = detailPunishment("EVIDENCE", 2, now.minus(Duration.ofMinutes(1)));
        String uploaded = StoredObjectRoute.of("modl_instance/evidence/EVIDENCE/clip.png");
        String external = "https://videos.example.org/clip";
        ban.setEvidence(new ArrayList<>(List.of(
            new PunishmentEvidence(null, uploaded, "file", "Console", null, now, "clip.png", "image/png", 10L),
            new PunishmentEvidence(null, external, "url", "Console", null, now, null, null, null))));
        when(punishmentRepository.findById("EVIDENCE")).thenReturn(Optional.of(
            new PunishmentRecord("player0000000001", UUID.randomUUID().toString(), "Steve", ban, 0)));

        PunishmentView view = service.getMinecraftPunishmentById(
            TestServers.server("server", "admin@example.com"), "EVIDENCE").orElseThrow();

        assertEquals(PANEL + uploaded, view.evidence().get(0).url());
        assertEquals(external, view.evidence().get(1).url());
    }

    @Test
    void aPunishmentWithAnUnknownIssuerIsFoundAsUnknownAndNotAsConsole() {
        PunishmentRepository punishmentRepository = mock(PunishmentRepository.class);
        PlayerStatusCalculator statusCalculator = mock(PlayerStatusCalculator.class);
        PunishmentQueryService service = new PunishmentQueryService(
            Clock.systemUTC(),
            mock(PlayerRepository.class),
            punishmentRepository,
            statusCalculator,
            mock(PunishmentTypeService.class),
            mock(OffenderThresholdSettingsService.class),
            mock(EvidenceUploadTokenService.class),
            mock(IssuerNameResolver.class),
            mock(TicketRepository.class),
            new StoredMediaLinks(mock(ObjectStorage.class)),
            punishmentViews(statusCalculator), TestMuteChannelRules.enforcing(statusCalculator)
        );
        PunishmentSearchRow imported = new PunishmentSearchRow("IMPORTED", "Steve", 2, PunishmentIssuerKind.UNKNOWN, null, null,
            "Cheating", Instant.EPOCH, Instant.MAX);
        when(punishmentRepository.findRecentSearchRows(anyInt())).thenReturn(List.of(imported));
        when(punishmentRepository.findSearchRow(any())).thenReturn(Optional.empty());
        Server server = TestServers.server("server", "admin@example.com");

        assertTrue(service.searchPunishments(server, "console", false).isEmpty());
        assertEquals(1, service.searchPunishments(server, "unknown", false).size());
    }

    private static MinecraftPunishmentViews punishmentViews(PlayerStatusCalculator statusCalculator) {
        return new MinecraftPunishmentViews(statusCalculator, evidenceLinks(), TestMuteChannelRules.enforcing(statusCalculator));
    }

    private static MinecraftEvidenceLinks evidenceLinks() {
        PublicUrls urls = new PublicUrls(new InstanceProperties(PANEL, null, null, null, null, null),
            mock(InstanceContext.class), 8080);
        return new MinecraftEvidenceLinks(new StoredMediaLinks(mock(ObjectStorage.class)), urls);
    }

    private static Punishment detailPunishment(String id, int typeOrdinal, Instant startedAt) {
        Punishment punishment = new Punishment();
        punishment.setId(id);
        punishment.setTypeOrdinal(typeOrdinal);
        punishment.setIssued(startedAt);
        punishment.setStarted(startedAt);
        punishment.setModifications(new ArrayList<>());
        punishment.setNotes(new ArrayList<>());
        punishment.setEvidence(new ArrayList<>());
        punishment.setAttachedTicketIds(new ArrayList<>());
        punishment.replaceData(new HashMap<>());
        return punishment;
    }

    @Test
    void previewPunishmentLowercasesUuidBeforeQueryingPlayerRepository() {
        PlayerRepository playerRepository = mock(PlayerRepository.class);
        PunishmentQueryService service = new PunishmentQueryService(
            Clock.systemUTC(),
            playerRepository,
            mock(PunishmentRepository.class),
            mock(PlayerStatusCalculator.class),
            mock(PunishmentTypeService.class),
            mock(OffenderThresholdSettingsService.class),
            mock(EvidenceUploadTokenService.class),
            mock(IssuerNameResolver.class),
            mock(TicketRepository.class),
            new StoredMediaLinks(mock(ObjectStorage.class)),
            punishmentViews(mock(PlayerStatusCalculator.class)), TestMuteChannelRules.enforcing(mock(PlayerStatusCalculator.class))
        );
        Server server = TestServers.server("server", "admin@example.com");
        when(playerRepository.findByMinecraftUuid("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"))
            .thenReturn(Optional.empty());

        service.previewPunishment(server, "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE", 1);

        verify(playerRepository).findByMinecraftUuid("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    }

    @Test
    void searchFindsAnOldBanByItsExactIdAndByItsPlayerName() {
        PlayerRepository playerRepository = mock(PlayerRepository.class);
        PunishmentRepository punishmentRepository = mock(PunishmentRepository.class);
        PlayerStatusCalculator statusCalculator = mock(PlayerStatusCalculator.class);
        PunishmentQueryService service = new PunishmentQueryService(
            Clock.systemUTC(),
            playerRepository,
            punishmentRepository,
            statusCalculator,
            mock(PunishmentTypeService.class),
            mock(OffenderThresholdSettingsService.class),
            mock(EvidenceUploadTokenService.class),
            mock(IssuerNameResolver.class),
            mock(TicketRepository.class),
            new StoredMediaLinks(mock(ObjectStorage.class)),
            punishmentViews(statusCalculator), TestMuteChannelRules.enforcing(statusCalculator)
        );
        Server server = TestServers.server("server", "admin@example.com");
        Player steve = Player.builder()
            .id("player0000000001")
            .minecraftUuid(UUID.randomUUID())
            .usernames(new ArrayList<>(List.of(new UsernameEntry("Steve", null))))
            .build();
        PunishmentSearchRow oldBan = new PunishmentSearchRow("OLDBANAA", "Steve", 2, PunishmentIssuerKind.CONSOLE, "Console", null,
            "Cheating", Instant.EPOCH, Instant.MAX);
        when(punishmentRepository.findRecentSearchRows(anyInt())).thenReturn(List.of());
        when(punishmentRepository.findSearchRow(any())).thenReturn(Optional.empty());
        when(punishmentRepository.findSearchRow("OLDBANAA")).thenReturn(Optional.of(oldBan));
        when(playerRepository.findByUsernameIgnoreCase("steve")).thenReturn(Optional.of(steve));
        when(punishmentRepository.findSearchRowsOfPlayer(steve.getId())).thenReturn(List.of(oldBan));

        for (String query : List.of("OLDBANAA", "steve")) {
            List<PunishmentSearchResult> results = service.searchPunishments(server, query, true);

            assertEquals(1, results.size());
            assertEquals("OLDBANAA", results.getFirst().id());
            assertEquals("Steve", results.getFirst().playerName());
            assertEquals("Active", results.getFirst().status());
        }
    }
}
