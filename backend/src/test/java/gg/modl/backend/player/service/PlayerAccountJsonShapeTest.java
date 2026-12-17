package gg.modl.backend.player.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import gg.modl.backend.player.dto.response.PlayerFetchResult;
import gg.modl.backend.player.dto.response.PlayerLookupResult;
import gg.modl.backend.player.dto.response.PlayerProfileResult;
import gg.modl.backend.support.ApplicationJson;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class PlayerAccountJsonShapeTest {
    private static final String PROFILE_JSON = """
        {"id":"player-id","minecraftUuid":"11111111-2222-3333-4444-555555555555","usernames":[{"username":"First","date":"1970-01-01T00:00:01.000Z"},{"username":"Current","date":"1970-01-01T00:00:03.000Z"}],"notes":[{"id":"note-1","text":"watch chat","date":"1970-01-01T00:00:01.500Z","issuerName":"Resolved Mod","issuerId":"staff-1","kind":"WARNING"}],"ipAddresses":[{"country":"NL","region":"North Holland","asn":"AS1234","proxy":true,"hosting":true,"firstLogin":"1970-01-01T00:00:01.000Z","logins":["1970-01-01T00:00:02.000Z"],"lastLogin":"1970-01-01T00:00:02.000Z","loginCount":4}],"punishments":[{"id":"p-1","issuerName":"Resolved Mod","issued":"1970-01-01T00:00:05.000Z","started":"1970-01-01T00:00:06.000Z","typeOrdinal":5,"type":"Cheating","modifications":[{"id":"mod-1","type":"MANUAL_DURATION_CHANGE","date":"1970-01-01T00:00:07.000Z","issuerName":"Resolved Mod","reason":"Shortened","effectiveDuration":3600000,"data":{"note":"kept"},"issuerId":"staff-1","appealTicketId":"ticket-9"}],"notes":[{"id":"pn-1","text":"manual note","issuerName":"Resolved Mod","date":"1970-01-01T00:00:08.000Z","issuerId":"staff-1"}],"evidence":[{"text":"screenshot","url":"https://example.com/e.png","type":"URL","uploadedBy":"Resolved Mod","uploadedAt":"1970-01-01T00:00:09.000Z","fileName":"e.png","fileType":"image/png","fileSize":2048,"uploadedById":"staff-1"}],"attachedTicketIds":["ticket-1"],"data":{"typeName":"Cheating","reason":"x-ray","duration":86400000,"altBlocking":true,"wipeAfterExpiry":true,"severity":"regular","status":"low","active":false,"isAppealable":true,"expires":3607000}}],"pendingNotifications":[{"id":"n-1","type":"ticket_reply","data":{"ticketId":"T-1","ticketUrl":"https://panel.example.com/ticket/T-1?key=abc"}}],"data":{"skinHash":"abc123","pendingNotifications":[{"id":"n-1","type":"ticket_reply","data":{"ticketId":"T-1","ticketUrl":"https://panel.example.com/ticket/T-1?key=abc"}}]},"punishmentCount":1,"noteCount":1}""";
    private static final String LOOKUP_JSON = """
        {"minecraftUuid":"11111111-2222-3333-4444-555555555555","currentUsername":"Current","previousUsernames":["First"],"firstSeen":"1970-01-01T00:00:01.000Z","lastSeen":"1970-01-01T00:00:03.000Z","isOnline":false,"punishmentStats":{"warnings":1,"bans":0,"activePunishments":0,"totalPunishments":1,"mutes":0,"kicks":0},"recentPunishments":[{"id":"p-1","type":"Cheating","issuer":"Resolved Mod","issuedAt":"1970-01-01T00:00:05.000Z","expiresAt":"1970-01-01T01:00:07.000Z","isActive":false}],"recentTickets":[{"id":"CHAT-1","title":"Chat report","category":"chat","status":"open","createdAt":"1970-01-01T00:00:03.000Z","lastUpdated":"1970-01-01T00:00:04.000Z"}],"profileUrl":"https://panel.example.com/panel/player/11111111-2222-3333-4444-555555555555"}""";
    private static final String MOJANG_PLAYER_JSON = """
        {"data":{},"pendingNotifications":[],"notes":[],"punishments":[],"ipAddresses":[],"usernames":[{"username":"Fresh"}],"minecraftUuid":"11111111-2222-3333-4444-555555555555"}""";
    private static final String MOJANG_LOOKUP_JSON = """
        {"minecraftUuid":"11111111-2222-3333-4444-555555555555","currentUsername":"Fresh","previousUsernames":[],"isOnline":false,"punishmentStats":{"warnings":0,"bans":0,"activePunishments":0,"totalPunishments":0,"mutes":0,"kicks":0},"recentPunishments":[],"recentTickets":[]}""";

    private final PlayerLookupFixture fixture = new PlayerLookupFixture();

    @Test
    void theProfileKeepsItsReleasedJson() {
        fixture.stores(PlayerLookupFixture.storedPlayer(PlayerLookupFixture.expiredWipingPunishment()));

        PlayerProfileResult.Found found = (PlayerProfileResult.Found) fixture.service.getPlayerByUuid(
            fixture.server, PlayerLookupFixture.PLAYER_UUID.toString(), 5, 5);

        assertJson(PROFILE_JSON, found.profile());
    }

    @Test
    void theLookupKeepsItsReleasedJson() {
        fixture.stores(PlayerLookupFixture.storedPlayer(PlayerLookupFixture.expiredWipingPunishment()));

        PlayerLookupResult.Found found =
            (PlayerLookupResult.Found) fixture.service.lookupPlayer(fixture.server, "Current", false);

        assertJson(LOOKUP_JSON, found.data());
    }

    @Test
    void theMojangFallbacksKeepTheirReleasedJson() {
        when(fixture.mojang.lookupByUsername("Fresh"))
            .thenReturn(Optional.of(new MojangApiService.MojangProfile("Fresh", PlayerLookupFixture.PLAYER_UUID)));

        PlayerFetchResult.Found fetched =
            (PlayerFetchResult.Found) fixture.service.getPlayerByUsername(fixture.server, "Fresh", true);
        PlayerLookupResult.Found looked =
            (PlayerLookupResult.Found) fixture.service.lookupPlayer(fixture.server, "Fresh", true);

        assertJson(MOJANG_PLAYER_JSON, fetched.player());
        assertJson(MOJANG_LOOKUP_JSON, looked.data());
    }

    private static void assertJson(String expected, Object value) {
        JsonNode actual = ApplicationJson.MAPPER.readTree(ApplicationJson.MAPPER.writeValueAsString(value));
        assertEquals(ApplicationJson.MAPPER.readTree(expected), actual);
    }
}
