package gg.modl.backend.player.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.PlayerService;
import gg.modl.backend.player.data.IPEntry;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerDataKeys;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentEvidence;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.punishment.PunishmentModification;
import gg.modl.backend.player.data.punishment.PunishmentNote;
import gg.modl.backend.player.dto.response.PlayerFetchResult;
import gg.modl.backend.player.dto.response.PlayerLookupResult;
import gg.modl.backend.player.dto.response.PlayerProfileResult;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.service.OffenderThresholdSettingsService;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.support.ApplicationJson;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class PlayerAccountJsonShapeTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID PLAYER_UUID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final String PANEL = "https://panel.example.com";
    private static final String PROFILE_JSON = """
        {"id":"player-id","minecraftUuid":"11111111-2222-3333-4444-555555555555","usernames":[{"username":"First","date":"1970-01-01T00:00:01.000Z"},{"username":"Current","date":"1970-01-01T00:00:03.000Z"}],"notes":[{"id":"note-1","text":"watch chat","date":"1970-01-01T00:00:01.500Z","issuerName":"Resolved Mod","issuerId":"staff-1","kind":"WARNING"}],"ipAddresses":[{"country":"NL","region":"North Holland","asn":"AS1234","proxy":true,"hosting":true,"firstLogin":"1970-01-01T00:00:01.000Z","logins":["1970-01-01T00:00:02.000Z"],"lastLogin":"1970-01-01T00:00:02.000Z","loginCount":4}],"punishments":[{"id":"p-1","issuerName":"Resolved Mod","issued":"1970-01-01T00:00:05.000Z","started":"1970-01-01T00:00:06.000Z","typeOrdinal":5,"modifications":[{"id":"mod-1","type":"MANUAL_DURATION_CHANGE","date":"1970-01-01T00:00:07.000Z","issuerName":"Resolved Mod","reason":"Shortened","effectiveDuration":3600000,"data":{"note":"kept"},"issuerId":"staff-1","appealTicketId":"ticket-9"}],"notes":[{"id":"pn-1","text":"manual note","issuerName":"Resolved Mod","date":"1970-01-01T00:00:08.000Z","issuerId":"staff-1"}],"evidence":[{"text":"screenshot","url":"https://example.com/e.png","type":"URL","uploadedBy":"Resolved Mod","uploadedAt":"1970-01-01T00:00:09.000Z","fileName":"e.png","fileType":"image/png","fileSize":2048,"uploadedById":"staff-1"}],"attachedTicketIds":["ticket-1"],"data":{"reason":"x-ray","duration":86400000,"altBlocking":true,"wipeAfterExpiry":true,"severity":"regular","status":"low","active":false,"isAppealable":true,"expires":3607000}}],"pendingNotifications":[{"id":"n-1","type":"ticket_reply","data":{"ticketId":"T-1","ticketUrl":"https://panel.example.com/ticket/T-1?key=abc"}}],"data":{"skinHash":"abc123","pendingNotifications":[{"id":"n-1","type":"ticket_reply","data":{"ticketId":"T-1","ticketUrl":"https://panel.example.com/ticket/T-1?key=abc"}}]},"punishmentCount":1,"noteCount":1}""";
    private static final String LOOKUP_JSON = """
        {"minecraftUuid":"11111111-2222-3333-4444-555555555555","currentUsername":"Current","previousUsernames":["First"],"firstSeen":"1970-01-01T00:00:01.000Z","lastSeen":"1970-01-01T00:00:03.000Z","isOnline":false,"punishmentStats":{"warnings":1,"bans":0,"activePunishments":0,"totalPunishments":1,"mutes":0,"kicks":0},"recentPunishments":[{"id":"p-1","issuer":"Resolved Mod","issuedAt":"1970-01-01T00:00:05.000Z","expiresAt":"1970-01-01T01:00:07.000Z","isActive":false}],"recentTickets":[{"id":"CHAT-1","title":"Chat report","category":"chat","status":"open","createdAt":"1970-01-01T00:00:03.000Z","lastUpdated":"1970-01-01T00:00:04.000Z"}],"profileUrl":"https://panel.example.com/panel/player/11111111-2222-3333-4444-555555555555"}""";
    private static final String MOJANG_PLAYER_JSON = """
        {"data":{},"pendingNotifications":[],"notes":[],"punishments":[],"ipAddresses":[],"usernames":[{"username":"Fresh"}],"minecraftUuid":"11111111-2222-3333-4444-555555555555"}""";
    private static final String MOJANG_LOOKUP_JSON = """
        {"minecraftUuid":"11111111-2222-3333-4444-555555555555","currentUsername":"Fresh","previousUsernames":[],"isOnline":false,"punishmentStats":{"warnings":0,"bans":0,"activePunishments":0,"totalPunishments":0,"mutes":0,"kicks":0},"recentPunishments":[],"recentTickets":[]}""";

    private PlayerLookupService service;
    private PlayerRepository playerRepository;
    private TicketRepository ticketRepository;
    private PlayerService playerService;
    private MojangApiService mojang;
    private IssuerNameResolver issuerNameResolver;
    private PunishmentTypeService punishmentTypeService;
    private Server server;

    @BeforeEach
    void setUp() {
        playerRepository = mock(PlayerRepository.class);
        ticketRepository = mock(TicketRepository.class);
        playerService = mock(PlayerService.class);
        mojang = mock(MojangApiService.class);
        issuerNameResolver = mock(IssuerNameResolver.class);
        punishmentTypeService = mock(PunishmentTypeService.class);
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        PlayerStatusCalculator statusCalculator = new PlayerStatusCalculator(
            punishmentTypeService, mock(OffenderThresholdSettingsService.class), clock);
        PublicUrls urls = new PublicUrls(new InstanceProperties(PANEL, null, null, null, null, null),
            mock(InstanceContext.class), 8080);
        service = new PlayerLookupService(playerRepository, ticketRepository, punishmentTypeService, mojang,
            statusCalculator, issuerNameResolver, playerService, mock(AccountLinkingService.class), urls,
            new PlayerNotificationLinks(urls),
            new MinecraftPunishmentViews(new PunishmentAccountState(statusCalculator),
                new MinecraftEvidenceLinks(new StoredMediaLinks(mock(ObjectStorage.class)), urls)),
            clock);
        server = TestServers.server("Demo", "admin@example.com");
        when(punishmentTypeService.getPunishmentTypes(server)).thenReturn(List.of(
            PunishmentType.builder().ordinal(5).name("Cheating").appealable(true).build()));
        when(issuerNameResolver.resolveForPlayerProfiles(any(), any())).thenReturn(Map.of("staff-1", "Resolved Mod"));
        when(issuerNameResolver.resolveForPunishments(any(), any())).thenReturn(Map.of("staff-1", "Resolved Mod"));
    }

    @Test
    void theProfileKeepsItsReleasedJson() {
        when(playerRepository.findByMinecraftUuid(PLAYER_UUID.toString(), PlayerParts.values()))
            .thenReturn(Optional.of(storedPlayer()));

        PlayerProfileResult.Found found =
            (PlayerProfileResult.Found) service.getPlayerByUuid(server, PLAYER_UUID.toString(), 5, 5);

        assertJson(PROFILE_JSON, found.profile());
    }

    @Test
    void theLookupKeepsItsReleasedJson() {
        when(playerService.findBestByUsername(any(), any(), any(PlayerParts[].class)))
            .thenReturn(Optional.of(storedPlayer()));
        when(ticketRepository.findByPlayer(PLAYER_UUID.toString())).thenReturn(List.of(Ticket.builder()
            .id("CHAT-1")
            .type(TicketCategory.CHAT)
            .subject("Chat report")
            .status(TicketStatus.OPEN)
            .created(Instant.ofEpochMilli(3_000L))
            .updatedAt(Instant.ofEpochMilli(4_000L))
            .build()));

        PlayerLookupResult.Found found = (PlayerLookupResult.Found) service.lookupPlayer(server, "Current", false);

        assertJson(LOOKUP_JSON, found.data());
    }

    @Test
    void theMojangFallbacksKeepTheirReleasedJson() {
        when(mojang.lookupByUsername("Fresh"))
            .thenReturn(Optional.of(new MojangApiService.MojangProfile("Fresh", PLAYER_UUID)));

        PlayerFetchResult.Found fetched = (PlayerFetchResult.Found) service.getPlayerByUsername(server, "Fresh", true);
        PlayerLookupResult.Found looked = (PlayerLookupResult.Found) service.lookupPlayer(server, "Fresh", true);

        assertJson(MOJANG_PLAYER_JSON, fetched.player());
        assertJson(MOJANG_LOOKUP_JSON, looked.data());
    }

    private static void assertJson(String expected, Object value) {
        JsonNode actual = ApplicationJson.MAPPER.valueToTree(value);
        assertEquals(ApplicationJson.MAPPER.readTree(expected), actual);
    }

    static Player storedPlayer() {
        Map<String, Object> data = new HashMap<>();
        data.put(PlayerDataKeys.PENDING_NOTIFICATIONS, List.of(Map.of("id", "n-1", "type", "ticket_reply",
            "data", Map.of("ticketId", "T-1", PlayerNotificationLinks.TICKET_PATH, "/ticket/T-1?key=abc"))));
        data.put("skinHash", "abc123");
        IPEntry address = IPEntry.builder()
            .ipAddress("203.0.113.7")
            .country("NL")
            .region("North Holland")
            .asn("AS1234")
            .proxy(true)
            .hosting(true)
            .firstLogin(Instant.ofEpochMilli(1_000L))
            .lastLogin(Instant.ofEpochMilli(2_000L))
            .loginCount(4)
            .build();
        NoteEntry note = NoteEntry.builder()
            .id("note-1")
            .text("watch chat")
            .date(Instant.ofEpochMilli(1_500L))
            .issuerId("staff-1")
            .kind(PlayerNoteKind.WARNING)
            .build();
        Map<String, Object> punishmentData = new LinkedHashMap<>();
        punishmentData.put("reason", "x-ray");
        punishmentData.put("duration", 86_400_000L);
        punishmentData.put("altBlocking", true);
        punishmentData.put("wipeAfterExpiry", true);
        punishmentData.put("severity", "regular");
        punishmentData.put("status", "low");
        Punishment punishment = new Punishment(
            "p-1", 5, null, "staff-1", PunishmentIssuerKind.STAFF, Instant.ofEpochMilli(5_000L),
            Instant.ofEpochMilli(6_000L),
            new ArrayList<>(List.of(new PunishmentModification("mod-1", "MANUAL_DURATION_CHANGE",
                Instant.ofEpochMilli(7_000L), null, "staff-1", "Shortened", 3_600_000L, "ticket-9",
                Map.of("note", "kept")))),
            new ArrayList<>(List.of(new PunishmentNote("pn-1", "manual note", Instant.ofEpochMilli(8_000L), null,
                "staff-1"))),
            new ArrayList<>(List.of(new PunishmentEvidence("screenshot", "https://example.com/e.png", "URL", null,
                "staff-1", Instant.ofEpochMilli(9_000L), "e.png", "image/png", 2048L))),
            new ArrayList<>(List.of("ticket-1")),
            punishmentData);
        return Player.builder()
            .id("player-id")
            .minecraftUuid(PLAYER_UUID)
            .usernames(List.of(
                new UsernameEntry("First", Instant.ofEpochMilli(1_000L)),
                new UsernameEntry("Current", Instant.ofEpochMilli(3_000L))))
            .notes(List.of(note))
            .ipAddresses(List.of(address))
            .punishments(List.of(punishment))
            .data(data)
            .build();
    }
}
