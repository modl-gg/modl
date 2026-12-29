package gg.modl.backend.player.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.address.AccountLinkingService;
import gg.modl.backend.player.data.IPEntry;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.notification.PlayerNotification;
import gg.modl.backend.player.notification.PlayerNotificationLinks;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentEvidence;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentNote;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettingsService;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.enforcement.TestMuteChannelRules;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.MinecraftEvidenceLinks;
import gg.modl.backend.punishment.view.MinecraftPunishmentViews;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.service.StoredMediaLinks;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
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

public final class PlayerLookupFixture {
    public static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    public static final UUID PLAYER_UUID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    public static final String PANEL = "https://panel.example.com";
    public static final int TYPE_ORDINAL = 5;
    static final Instant FIRST_SEEN = Instant.ofEpochMilli(1_000L);
    static final PlayerParts[] PROFILE_PARTS =
        {PlayerParts.USERNAMES, PlayerParts.NOTES, PlayerParts.IPS, PlayerParts.LINKS, PlayerParts.PUNISHMENTS};

    public final PlayerRepository playerRepository = mock(PlayerRepository.class);
    public final TicketRepository ticketRepository = mock(TicketRepository.class);
    public final PlayerService playerService = mock(PlayerService.class);
    public final MojangApiService mojang = mock(MojangApiService.class);
    public final PunishmentTypeService punishmentTypeService = mock(PunishmentTypeService.class);
    final AccountLinkingService accountLinkingService = mock(AccountLinkingService.class);
    final IssuerNameResolver issuerNameResolver = mock(IssuerNameResolver.class);
    public final Server server = TestServers.server("Demo", "admin@example.com");
    public final PlayerStatusCalculator statusCalculator;
    public final PlayerLookupService service;

    public PlayerLookupFixture() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        statusCalculator = new PlayerStatusCalculator(
            punishmentTypeService, mock(OffenderThresholdSettingsService.class), clock);
        PublicUrls urls = new PublicUrls(new InstanceProperties(PANEL, null, null, null, null, null),
            mock(InstanceContext.class), 8080);
        service = new PlayerLookupService(playerRepository, ticketRepository, punishmentTypeService, mojang,
            statusCalculator, issuerNameResolver, playerService, accountLinkingService, urls,
            new MinecraftPunishmentViews(statusCalculator,
                new MinecraftEvidenceLinks(new StoredMediaLinks(mock(ObjectStorage.class)), urls), TestMuteChannelRules.enforcing(statusCalculator)),
            clock);
        when(punishmentTypeService.getPunishmentTypes(server)).thenReturn(List.of(
            PunishmentType.builder().ordinal(Punishment.KICK_TYPE_ORDINAL).name("Kick").build(),
            PunishmentType.builder().ordinal(TYPE_ORDINAL).name("Cheating").appealable(true).build()));
        when(punishmentTypeService.getPunishmentTypeName(server, Punishment.KICK_TYPE_ORDINAL)).thenReturn("Kick");
        when(punishmentTypeService.getPunishmentTypeName(server, TYPE_ORDINAL)).thenReturn("Cheating");
        when(issuerNameResolver.resolveForPlayerProfiles(any(), any())).thenReturn(Map.of("staff-1", "Resolved Mod"));
        when(issuerNameResolver.resolveForPunishments(any(), any())).thenReturn(Map.of("staff-1", "Resolved Mod"));
    }

    public void stores(Player player) {
        when(playerRepository.findByMinecraftUuid(PLAYER_UUID.toString(), PlayerLookupFixture.PROFILE_PARTS))
            .thenReturn(Optional.of(player));
        findsByName(player);
        when(playerRepository.firstSeenAt(player.getId())).thenReturn(Optional.of(FIRST_SEEN));
        when(ticketRepository.findByPlayer(PLAYER_UUID.toString())).thenReturn(List.of(chatReport()));
    }

    void findsByName(Player player) {
        when(playerService.findBestByUsername(any(), any(PlayerParts[].class))).thenReturn(Optional.of(player));
    }

    static TicketSummary chatReport() {
        return TicketSummary.builder()
            .id("CHAT-1")
            .type(TicketCategory.CHAT)
            .subject("Chat report")
            .status(TicketStatus.OPEN)
            .createdAt(Instant.ofEpochMilli(3_000L))
            .updatedAt(Instant.ofEpochMilli(4_000L))
            .build();
    }

    public static Player storedPlayer(Punishment... punishments) {
        Map<String, Object> data = new HashMap<>();
        data.put("skinHash", "abc123");
        IPEntry address = IPEntry.builder()
            .ipAddress("203.0.113.7")
            .country("NL")
            .region("North Holland")
            .asn("AS1234")
            .proxy(true)
            .hosting(true)
            .firstLogin(FIRST_SEEN)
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
        return Player.builder()
            .id("player-id")
            .minecraftUuid(PLAYER_UUID)
            .usernames(List.of(
                new UsernameEntry("First", FIRST_SEEN),
                new UsernameEntry("Current", Instant.ofEpochMilli(3_000L))))
            .notes(List.of(note))
            .ipAddresses(List.of(address))
            .punishments(new ArrayList<>(List.of(punishments)))
            .pendingNotifications(List.of(new PlayerNotification("n-1", "ticket_reply", "Staff replied",
                Map.of("ticketId", "T-1", PlayerNotificationLinks.TICKET_PATH, "/ticket/T-1?key=abc"),
                Instant.ofEpochMilli(10_000L))))
            .data(data)
            .build();
    }

    public static Punishment expiredWipingPunishment() {
        Map<String, Object> punishmentData = new LinkedHashMap<>();
        punishmentData.put("reason", "x-ray");
        punishmentData.put("duration", 86_400_000L);
        punishmentData.put("altBlocking", true);
        punishmentData.put("wipeAfterExpiry", true);
        punishmentData.put("severity", "regular");
        punishmentData.put("status", "low");
        return new Punishment(
            "p-1", TYPE_ORDINAL, null, "staff-1", PunishmentIssuerKind.STAFF, Instant.ofEpochMilli(5_000L),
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
    }

    public static Punishment runningPunishment() {
        return new Punishment(
            "p-2", TYPE_ORDINAL, null, "staff-1", PunishmentIssuerKind.STAFF, NOW.minusSeconds(120),
            NOW.minusSeconds(60),
            new ArrayList<>(List.of(new PunishmentModification("mod-2", "AUTOMATED_CONFIRMED", NOW.minusSeconds(40), null,
                "staff-1", "", null, null, null))),
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
            new LinkedHashMap<>(Map.of("reason", "spam", "enforcementCategory", "MUTE")));
    }

    public static Punishment unstartedPunishment() {
        return new Punishment(
            "p-3", TYPE_ORDINAL, "AI Moderator", null, PunishmentIssuerKind.AUTOMATED, NOW.minusSeconds(30), null,
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
            new LinkedHashMap<>(Map.of("status", "Unstarted", "enforcementCategory", "BAN")));
    }

    public static Punishment kick() {
        return new Punishment(
            "p-4", Punishment.KICK_TYPE_ORDINAL, null, "staff-1", PunishmentIssuerKind.STAFF, NOW.minusSeconds(10),
            NOW.minusSeconds(10), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
            new LinkedHashMap<>(Map.of("reason", "afk")));
    }

    public static Player everyKindOfPlayer() {
        return storedPlayer(expiredWipingPunishment(), runningPunishment(), unstartedPunishment(), kick());
    }
}
