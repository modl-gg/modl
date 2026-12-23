package gg.modl.backend.player.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.legacyStruct;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Message;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.dto.response.LoginCheckResult;
import gg.modl.backend.player.dto.response.PendingStatWipeView;
import gg.modl.backend.player.dto.response.PlayerLookupResult;
import gg.modl.backend.player.dto.response.PlayerProfileResult;
import gg.modl.backend.player.dto.response.PlayerReportsResult;
import gg.modl.backend.player.service.DeliveredPunishments;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.player.service.PlayerLookupFixture;
import gg.modl.backend.player.service.TestMuteChannelRules;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.dto.response.MinecraftReportView;
import gg.modl.proto.modl.v1.Account;
import gg.modl.proto.modl.v1.IPEntry;
import gg.modl.proto.modl.v1.MuteChannel;
import gg.modl.proto.modl.v1.NoteEntry;
import gg.modl.proto.modl.v1.PendingStatWipe;
import gg.modl.proto.modl.v1.PlayerLookupResponse;
import gg.modl.proto.modl.v1.PlayerNoteKind;
import gg.modl.proto.modl.v1.PlayerProfileResponse;
import gg.modl.proto.modl.v1.PunishmentEvidence;
import gg.modl.proto.modl.v1.PunishmentModification;
import gg.modl.proto.modl.v1.PunishmentNote;
import gg.modl.proto.modl.v1.PunishmentResponse;
import gg.modl.proto.modl.v1.ReportEntry;
import gg.modl.proto.modl.v1.UsernameEntry;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class PlayerAccountWireTest {
    private static final String UUID = PlayerLookupFixture.PLAYER_UUID.toString();
    private static final Instant NOW = PlayerLookupFixture.NOW;
    private static final Set<String> ACCOUNT_FIELDS_NEVER_SENT = Set.of("pending_notifications");
    private static final Set<String> PUNISHMENT_FIELDS_ONLY_IN_CROSS_PLAYER_LISTS =
        Set.of("player_uuid", "player_username", "duration", "silent");
    private static final Set<String> PUNISHMENT_FIELDS_ONLY_FOR_MUTES_WITH_A_VOICE_CHOICE = Set.of("voice_mute");
    private static final Set<String> PUNISHMENT_FIELDS_NOT_SENT_IN_THE_PROFILE =
        Stream.of(PUNISHMENT_FIELDS_ONLY_IN_CROSS_PLAYER_LISTS, PUNISHMENT_FIELDS_ONLY_FOR_MUTES_WITH_A_VOICE_CHOICE)
            .flatMap(Set::stream)
            .collect(Collectors.toUnmodifiableSet());
    private static final Set<String> ADDRESS_FIELDS_NEVER_SENT = Set.of("ip_address", "vpn_status");
    private static final Set<String> LOOKUP_FIELDS_NEVER_SENT =
        Set.of("current_server", "ip_address", "country", "tickets_url");
    private static final Set<String> STATS_FIELDS_NEVER_SENT = Set.of("status", "points");

    private final PlayerLookupFixture fixture = new PlayerLookupFixture();
    private final Player player = PlayerLookupFixture.everyKindOfPlayer();

    @Test
    void theProfileCarriesEveryStoredAccountField() {
        fixture.stores(player);

        PlayerProfileResult.Found found =
            (PlayerProfileResult.Found) fixture.service.getPlayerByUuid(fixture.server, UUID, 10, 10);
        PlayerProfileResponse response = MinecraftPlayerProtoMapper.toPlayerProfileResponse(found.profile());

        assertEquals(expectedProfile(), response);
        assertEveryFieldSet(response, Set.of());
        assertEveryFieldSet(response.getProfile(), ACCOUNT_FIELDS_NEVER_SENT);
        assertEveryFieldSet(response.getProfile().getUsernames(0), Set.of());
        assertEveryFieldSet(response.getProfile().getNotes(0), Set.of());
        assertEveryFieldSet(response.getProfile().getIpAddresses(0), ADDRESS_FIELDS_NEVER_SENT);
        assertEveryFieldSetAcross(response.getProfile().getPunishmentsList(),
            PUNISHMENT_FIELDS_NOT_SENT_IN_THE_PROFILE);
    }

    @Test
    void theLookupCarriesEveryStoredLookupField() {
        player.data().setOnline(true);
        fixture.stores(player);

        PlayerLookupResponse response = MinecraftPlayerProtoMapper.toPlayerLookupResponse(
            (PlayerLookupResult.Found) fixture.service.lookupPlayer(fixture.server, "Current", false));

        assertEquals(expectedLookup(), response.getData());
        assertEveryFieldSet(response.getData(), LOOKUP_FIELDS_NEVER_SENT);
        assertEveryFieldSet(response.getData().getPunishmentStats(), STATS_FIELDS_NEVER_SENT);
        assertEveryFieldSetAcross(response.getData().getRecentPunishmentsList(), Set.of());
        assertEveryFieldSet(response.getData().getRecentTickets(0), Set.of());
    }

    @Test
    void aDueStatWipeReachesTheLoginCheckWire() {
        List<PendingStatWipeView> wipes = new DeliveredPunishments(fixture.statusCalculator,
            fixture.punishmentTypeService, mock(IssuerNameResolver.class), TestMuteChannelRules.enforcing(fixture.statusCalculator)).pendingStatWipes(player, "Current");

        PendingStatWipe loginWipe = MinecraftPlayerProtoMapper
            .toLoginCheckResponse(new LoginCheckResult(List.of(), wipes, false, null))
            .getPendingStatWipes(0);

        assertEquals(List.of(new PendingStatWipeView(UUID, "Current", "p-1")), wipes);
        assertEquals(PendingStatWipe.newBuilder().setMinecraftUuid(UUID).setUsername("Current").setPunishmentId("p-1")
            .build(), loginWipe);
        assertEveryFieldSet(loginWipe, Set.of());
    }

    @Test
    void thePlayerReportsShareTheReportListingWire() {
        MinecraftReportView report = new MinecraftReportView("R-1", "chat", "Reporter", "reporter-uuid", UUID,
            "Current", "Bad words", "He said things", "open", "high", Instant.ofEpochMilli(1_000L),
            List.of("staff-1"), List.of(new Ticket.ChatMessage("hello", Instant.ofEpochMilli(900L), "Current")),
            "/replay/abc");

        ReportEntry entry = MinecraftPlayerProtoMapper.toReportsResponse(new PlayerReportsResult(List.of(report)))
            .getReports(0);

        assertEveryFieldSet(entry, Set.of());
        assertEquals("He said things", entry.getContent());
        assertEquals("Current", entry.getReportedPlayerName());
    }

    private static PlayerProfileResponse expectedProfile() {
        return PlayerProfileResponse.newBuilder()
            .setStatus(200)
            .setPunishmentCount(4)
            .setNoteCount(1)
            .setProfile(Account.newBuilder()
                .setId("player-id")
                .setMinecraftUuid(UUID)
                .addUsernames(UsernameEntry.newBuilder().setUsername("First").setDate("1970-01-01T00:00:01Z"))
                .addUsernames(UsernameEntry.newBuilder().setUsername("Current").setDate("1970-01-01T00:00:03Z"))
                .addNotes(NoteEntry.newBuilder()
                    .setId("note-1")
                    .setText("watch chat")
                    .setDate("1970-01-01T00:00:01.500Z")
                    .setIssuerName("Resolved Mod")
                    .setIssuerId("staff-1")
                    .setKind(PlayerNoteKind.PLAYER_NOTE_KIND_WARNING))
                .addIpAddresses(IPEntry.newBuilder()
                    .setCountry("NL")
                    .setRegion("North Holland")
                    .setAsn("AS1234")
                    .setProxy(true)
                    .setHosting(true)
                    .setFirstLogin("1970-01-01T00:00:01Z")
                    .addLogins("1970-01-01T00:00:02Z")
                    .setLastLogin("1970-01-01T00:00:02Z")
                    .setLoginCount(4))
                .addPunishments(kickResponse())
                .addPunishments(unstartedResponse())
                .addPunishments(runningResponse())
                .addPunishments(expiredResponse())
                .setData(legacyStruct(Map.of("skinHash", "abc123"))))
            .build();
    }

    private static PunishmentResponse expiredResponse() {
        return PunishmentResponse.newBuilder()
            .setId("p-1")
            .setType("Cheating")
            .setTypeOrdinal(PlayerLookupFixture.TYPE_ORDINAL)
            .setIssuerName("Resolved Mod")
            .setIssued(5_000L)
            .setStarted(6_000L)
            .setIsAppealable(true)
            .setReason("x-ray")
            .setSeverity("regular")
            .setStatus("low")
            .setActive(false)
            .setExpires(3_607_000L)
            .setAltBlocking(true)
            .setStatWiping(true)
            .addModifications(PunishmentModification.newBuilder()
                .setId("mod-1")
                .setType("MANUAL_DURATION_CHANGE")
                .setDate(7_000L)
                .setEffectiveDuration(3_600_000L))
            .addNotes(PunishmentNote.newBuilder()
                .setId("pn-1")
                .setText("manual note")
                .setDate(8_000L)
                .setIssuerName("Resolved Mod"))
            .addEvidence(PunishmentEvidence.newBuilder()
                .setType("URL")
                .setText("screenshot")
                .setUrl("https://example.com/e.png")
                .setUploadedBy("Resolved Mod")
                .setUploadedAt(9_000L)
                .setFileName("e.png")
                .setFileType("image/png")
                .setFileSize(2048L))
            .addAttachedTicketIds("ticket-1")
            .build();
    }

    private static PunishmentResponse runningResponse() {
        return PunishmentResponse.newBuilder()
            .setId("p-2")
            .setType("Cheating")
            .setTypeOrdinal(PlayerLookupFixture.TYPE_ORDINAL)
            .setIssuerName("Resolved Mod")
            .setIssued(NOW.minusSeconds(120).toEpochMilli())
            .setStarted(NOW.minusSeconds(60).toEpochMilli())
            .setIsAppealable(true)
            .setReason("spam")
            .setActive(true)
            .setAltBlocking(false)
            .setStatWiping(false)
            .setEffectiveCategory("MUTE")
            .addModifications(PunishmentModification.newBuilder()
                .setId("mod-2")
                .setType("AUTOMATED_CONFIRMED")
                .setDate(NOW.minusSeconds(40).toEpochMilli()))
            .setAutomatedConfirmed(true)
            .addChannels(MuteChannel.MUTE_CHANNEL_CHAT)
            .addChannels(MuteChannel.MUTE_CHANNEL_VOICE)
            .build();
    }

    private static PunishmentResponse unstartedResponse() {
        return PunishmentResponse.newBuilder()
            .setId("p-3")
            .setType("Cheating")
            .setTypeOrdinal(PlayerLookupFixture.TYPE_ORDINAL)
            .setIssuerName("AI Moderator")
            .setIssued(NOW.minusSeconds(30).toEpochMilli())
            .setIsAppealable(true)
            .setStatus("Unstarted")
            .setActive(false)
            .setAltBlocking(false)
            .setStatWiping(false)
            .setEffectiveCategory("BAN")
            .setUnstarted(true)
            .setAwaitingConfirmation(true)
            .build();
    }

    private static PunishmentResponse kickResponse() {
        return PunishmentResponse.newBuilder()
            .setId("p-4")
            .setType("Kick")
            .setTypeOrdinal(0)
            .setIssuerName("Resolved Mod")
            .setIssued(NOW.minusSeconds(10).toEpochMilli())
            .setStarted(NOW.minusSeconds(10).toEpochMilli())
            .setReason("afk")
            .setActive(false)
            .setAltBlocking(false)
            .setStatWiping(false)
            .build();
    }

    private static PlayerLookupResponse.PlayerLookupData expectedLookup() {
        return PlayerLookupResponse.PlayerLookupData.newBuilder()
            .setMinecraftUuid(UUID)
            .setCurrentUsername("Current")
            .addPreviousUsernames("First")
            .setFirstSeen("1970-01-01T00:00:01Z")
            .setLastSeen("1970-01-01T00:00:03Z")
            .setIsOnline(true)
            .setProfileUrl(PlayerLookupFixture.PANEL + "/panel/player/" + UUID)
            .setPunishmentStats(PlayerLookupResponse.PlayerLookupPunishmentStats.newBuilder()
                .setTotalPunishments(4)
                .setActivePunishments(1)
                .setBans(1)
                .setMutes(1)
                .setKicks(1)
                .setWarnings(1))
            .addRecentPunishments(recent("p-4", "Kick", NOW.minusSeconds(10), "", false))
            .addRecentPunishments(recent("p-3", "Cheating", NOW.minusSeconds(30), "", false).toBuilder().setIssuer("AI Moderator"))
            .addRecentPunishments(recent("p-2", "Cheating", NOW.minusSeconds(120), "", true))
            .addRecentPunishments(recent("p-1", "Cheating", Instant.ofEpochMilli(5_000L), "1970-01-01T01:00:07Z", false))
            .addRecentTickets(PlayerLookupResponse.PlayerLookupRecentTicket.newBuilder()
                .setId("CHAT-1")
                .setTitle("Chat report")
                .setCategory("chat")
                .setStatus("open")
                .setCreatedAt("1970-01-01T00:00:03Z")
                .setLastUpdated("1970-01-01T00:00:04Z"))
            .build();
    }

    private static PlayerLookupResponse.PlayerLookupRecentPunishment recent(String id, String type, Instant issued,
                                                                           String expires, boolean active) {
        return PlayerLookupResponse.PlayerLookupRecentPunishment.newBuilder()
            .setId(id)
            .setType(type)
            .setIssuer("Resolved Mod")
            .setIssuedAt(issued.toString())
            .setExpiresAt(expires)
            .setIsActive(active)
            .build();
    }

    private static void assertEveryFieldSet(Message message, Set<String> neverSent) {
        assertEveryFieldSetAcross(List.of(message), neverSent);
    }

    private static void assertEveryFieldSetAcross(List<? extends Message> messages, Set<String> neverSent) {
        List<String> unset = messages.getFirst().getDescriptorForType().getFields().stream()
            .filter(field -> !neverSent.contains(field.getName()))
            .filter(field -> messages.stream().noneMatch(message -> isSet(message, field)))
            .map(FieldDescriptor::getName)
            .toList();
        assertEquals(List.of(), unset);
    }

    private static boolean isSet(Message message, FieldDescriptor field) {
        if (field.isRepeated()) {
            return message.getRepeatedFieldCount(field) > 0;
        }
        if (field.hasPresence()) {
            return message.hasField(field);
        }
        return !message.getField(field).equals(field.getDefaultValue());
    }
}
