package gg.modl.backend.player.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.punishment.dto.response.AutomatedReview;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.player.dto.request.AcknowledgeNotificationsRequest;
import gg.modl.backend.player.dto.request.MinecraftCreatePlayerNoteRequest;
import gg.modl.backend.player.dto.response.AcknowledgeResult;
import gg.modl.backend.player.dto.response.CreateNoteResult;
import gg.modl.backend.player.address.LinkedAccountsResult;
import gg.modl.backend.player.dto.response.OnlinePlayerView;
import gg.modl.backend.player.dto.response.OnlinePlayersResult;
import gg.modl.backend.player.dto.response.PaginatedNotesResult;
import gg.modl.backend.punishment.dto.response.PaginatedPunishmentsResult;
import gg.modl.backend.punishment.dto.response.PardonResult;
import gg.modl.backend.player.dto.response.PlayerAccountView;
import gg.modl.backend.player.dto.response.PlayerFetchResult;
import gg.modl.backend.player.dto.response.PlayerLookupResult;
import gg.modl.backend.player.dto.response.PlayerLookupView;
import gg.modl.backend.player.dto.response.PlayerNoteView;
import gg.modl.backend.player.dto.response.PlayerProfileResult;
import gg.modl.backend.player.dto.response.PlayerReportsResult;
import gg.modl.backend.punishment.dto.response.PunishmentView;
import gg.modl.backend.player.service.MinecraftPlayerService;
import gg.modl.backend.player.service.PlayerLookupService;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ApplicationJson;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.dto.response.MinecraftReportView;
import gg.modl.backend.punishment.view.TestPunishmentViews;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.JsonNode;

class MinecraftPlayerV1EnvelopeGoldenTest {


    private static final String UUID = "11111111-2222-3333-4444-555555555555";
    private static final PlayerAccountView PROFILE = PlayerAccountView.unknown(UUID, "Byteful");
    private static final String PROFILE_JSON = "{\"minecraftUuid\":\"" + UUID + "\",\"usernames\":[{\"username\":\"Byteful\"}],"
        + "\"notes\":[],\"ipAddresses\":[],\"punishments\":[],\"pendingNotifications\":[],\"data\":{}}";
    private static final PlayerLookupView DATA = PlayerLookupView.unknown(UUID, "Byteful");
    private static final PlayerNoteView NOTE =
        new PlayerNoteView("note-1", "hi", Instant.EPOCH, null, null, PlayerNoteKind.NOTE);
    private static final String PLAYER_NOT_FOUND_BODY =
        "{\"status\":404,\"error\":\"Player not found\",\"message\":\"Player not found\",\"code\":\"NOT_FOUND\"}";

    private MinecraftPlayerService playerService;
    private PlayerLookupService lookupService;
    private MinecraftPlayerController controller;
    private MinecraftNotificationController notificationController;
    private HttpServletRequest request;

    @BeforeEach
    void setUp() {
        playerService = mock(MinecraftPlayerService.class);
        lookupService = mock(PlayerLookupService.class);
        controller = new MinecraftPlayerController(playerService, lookupService);
        notificationController = new MinecraftNotificationController(playerService);
        request = mock(HttpServletRequest.class);
        when(request.getAttribute(RequestAttribute.SERVER)).thenReturn(mock(Server.class));
    }

    @Test
    void getOnlinePlayersRendersPlayersEnvelope() throws Exception {
        when(playerService.getOnlinePlayers(any(), any())).thenReturn(new OnlinePlayersResult(List.of(), null));

        ResponseEntity<Map<String, Object>> response = controller.getOnlinePlayers(request, null, null);

        assertEnvelope(response, 200, "{\"status\":200,\"players\":[]}");
    }

    @Test
    void getOnlinePlayersRendersEachPlayer() throws Exception {
        when(playerService.getOnlinePlayers(any(), any())).thenReturn(new OnlinePlayersResult(List.of(
            new OnlinePlayerView(UUID, "Byteful", Instant.EPOCH, 12_000L),
            new OnlinePlayerView(UUID, "Unknown", null, 0L)), null));

        ResponseEntity<Map<String, Object>> response = controller.getOnlinePlayers(request, null, null);

        assertEnvelope(response, 200, "{\"status\":200,\"players\":[{\"uuid\":\"" + UUID + "\",\"username\":\"Byteful\","
            + "\"joinedAt\":\"1970-01-01T00:00:00.000Z\",\"totalPlaytimeMs\":12000},{\"uuid\":\"" + UUID + "\","
            + "\"username\":\"Unknown\",\"totalPlaytimeMs\":0}]}");
    }

    @Test
    void getOnlinePlayersAddsTheNextCursorOnlyWhenMorePagesExist() throws Exception {
        when(playerService.getOnlinePlayers(any(), any())).thenReturn(new OnlinePlayersResult(List.of(), "p-500"));

        ResponseEntity<Map<String, Object>> response = controller.getOnlinePlayers(request, null, 500);

        assertEnvelope(response, 200, "{\"status\":200,\"players\":[],\"nextCursor\":\"p-500\"}");
    }

    @Test
    void getPlayerByUuidFoundRendersProfileEnvelope() throws Exception {
        when(lookupService.getPlayerByUuid(any(), any(), any(), any()))
            .thenReturn(new PlayerProfileResult.Found(PROFILE));

        ResponseEntity<Map<String, Object>> response = controller.getPlayerByUuid(UUID, null, null, request);

        assertEnvelope(response, 200, "{\"status\":200,\"profile\":" + PROFILE_JSON + "}");
    }

    @Test
    void getPlayerByUuidNotFoundRendersFrozenErrorBody() throws Exception {
        when(lookupService.getPlayerByUuid(any(), any(), any(), any()))
            .thenReturn(new PlayerProfileResult.NotFound("Player not found"));

        assertError(() -> controller.getPlayerByUuid(UUID, null, null, request), 404, PLAYER_NOT_FOUND_BODY);
    }

    @Test
    void getPlayerByQueryFoundRendersPlayerEnvelope() throws Exception {
        when(lookupService.getPlayerByMinecraftUuid(any(), any(), anyBoolean()))
            .thenReturn(new PlayerFetchResult.Found("Player found", PROFILE));

        ResponseEntity<Map<String, Object>> response = controller.getPlayerByQuery(UUID, true, request);

        assertEnvelope(response, 200, "{\"status\":200,\"message\":\"Player found\",\"player\":" + PROFILE_JSON + "}");
    }

    @Test
    void getPlayerByQueryInvalidRequestRendersCodedBadRequestBody() throws Exception {
        when(lookupService.getPlayerByMinecraftUuid(any(), any(), anyBoolean()))
            .thenReturn(new PlayerFetchResult.InvalidRequest("minecraftUuid parameter required"));

        assertError(() -> controller.getPlayerByQuery(UUID, true, request), 400,
            "{\"status\":400,\"error\":\"minecraftUuid parameter required\",\"message\":\"minecraftUuid parameter required\","
                + "\"code\":\"INVALID_ARGUMENT\"}");
    }

    @Test
    void getPlayerByQueryNotFoundRendersFrozenErrorBody() throws Exception {
        when(lookupService.getPlayerByMinecraftUuid(any(), any(), anyBoolean()))
            .thenReturn(new PlayerFetchResult.NotFound("Player not found"));

        assertError(() -> controller.getPlayerByQuery(UUID, true, request), 404, PLAYER_NOT_FOUND_BODY);
    }

    @Test
    void lookupPlayerFoundRendersDataEnvelope() throws Exception {
        when(lookupService.lookupPlayer(any(), any(), anyBoolean()))
            .thenReturn(new PlayerLookupResult.Found("Player found", DATA));

        ResponseEntity<Map<String, Object>> response = controller.lookupPlayer(
            new MinecraftPlayerController.LookupRequest("Byteful", true), request);

        assertEnvelope(response, 200, "{\"status\":200,\"message\":\"Player found\",\"data\":{\"minecraftUuid\":\"" + UUID
            + "\",\"currentUsername\":\"Byteful\",\"previousUsernames\":[],\"isOnline\":false,\"punishmentStats\":"
            + "{\"totalPunishments\":0,\"activePunishments\":0,\"bans\":0,\"mutes\":0,\"kicks\":0,\"warnings\":0},"
            + "\"recentPunishments\":[],\"recentTickets\":[]}}");
    }

    @Test
    void lookupPlayerNotFoundRendersFrozenErrorBody() throws Exception {
        when(lookupService.lookupPlayer(any(), any(), anyBoolean()))
            .thenReturn(new PlayerLookupResult.NotFound("Player not found"));

        assertError(() -> controller.lookupPlayer(new MinecraftPlayerController.LookupRequest("Byteful", true), request),
            404, PLAYER_NOT_FOUND_BODY);
    }

    @Test
    void createNoteCreatedRendersSuccessEnvelope() throws Exception {
        when(playerService.createNote(any(), any(), any(), any(), any(), any()))
            .thenReturn(new CreateNoteResult.Created("Note added"));

        ResponseEntity<Map<String, Object>> response = controller.createPlayerNote(
            UUID, new MinecraftCreatePlayerNoteRequest("text", "Mod", null, true, PlayerNoteKind.NOTE), request);

        assertEnvelope(response, 200, "{\"status\":200,\"success\":true,\"message\":\"Note added\"}");
    }

    @Test
    void createNoteNotFoundRendersFrozenErrorBody() throws Exception {
        when(playerService.createNote(any(), any(), any(), any(), any(), any()))
            .thenReturn(new CreateNoteResult.NotFound("Player not found"));

        assertError(() -> controller.createPlayerNote(
            UUID, new MinecraftCreatePlayerNoteRequest("text", "Mod", null, true, PlayerNoteKind.NOTE), request),
            404, PLAYER_NOT_FOUND_BODY);
    }

    @Test
    void linkedAccountsPaginatedRendersFullEnvelope() throws Exception {
        when(lookupService.getLinkedAccounts(any(), any(), any(), any()))
            .thenReturn(new LinkedAccountsResult.Found(List.of(), 4, 2, true, true));

        ResponseEntity<Map<String, Object>> response = controller.getLinkedAccounts(UUID, 2, 3, request);

        assertEnvelope(response, 200,
            "{\"status\":200,\"linkedAccounts\":[],\"totalCount\":4,\"page\":2,\"hasMore\":true,\"truncated\":true}");
    }

    @Test
    void linkedAccountsUnpaginatedOmitsPaginationKeys() throws Exception {
        when(lookupService.getLinkedAccounts(any(), any(), any(), any()))
            .thenReturn(new LinkedAccountsResult.Found(List.of(), null, null, null, false));

        ResponseEntity<Map<String, Object>> response = controller.getLinkedAccounts(UUID, null, null, request);

        assertEnvelope(response, 200, "{\"status\":200,\"linkedAccounts\":[]}");
    }

    @Test
    void linkedAccountsNotFoundRendersFrozenErrorBody() throws Exception {
        when(lookupService.getLinkedAccounts(any(), any(), any(), any()))
            .thenReturn(new LinkedAccountsResult.NotFound("Player not found"));

        assertError(() -> controller.getLinkedAccounts(UUID, null, null, request), 404, PLAYER_NOT_FOUND_BODY);
    }

    @Test
    void getPlayerPunishmentsFoundRendersPaginatedEnvelope() throws Exception {
        PunishmentView view = new PunishmentView("p-1", "Mod", Instant.ofEpochMilli(1_600_000_000_000L), null,
            1, "Ban", List.of(), List.of(), List.of(), List.of(), Map.of(), null, null, TestPunishmentViews.ENDED, AutomatedReview.NONE);
        when(playerService.getPlayerPunishments(any(), any(), anyInt(), anyInt()))
            .thenReturn(new PaginatedPunishmentsResult.Found(List.of(view), 1, 1, false));

        ResponseEntity<Map<String, Object>> response = controller.getPlayerPunishments(UUID, 1, 7, request);

        assertEquals(200, response.getStatusCode().value());
        JsonNode body = ApplicationJson.MAPPER.readTree(ApplicationJson.MAPPER.writeValueAsString(response.getBody()));
        assertEquals(200, body.get("status").asInt());
        assertEquals(1, body.get("totalCount").asInt());
        assertEquals(1, body.get("page").asInt());
        assertEquals(false, body.get("hasMore").asBoolean());
        assertEquals("p-1", body.get("punishments").get(0).get("id").asString());
    }

    @Test
    void getPlayerPunishmentsNotFoundRendersFrozenErrorBody() throws Exception {
        when(playerService.getPlayerPunishments(any(), any(), anyInt(), anyInt()))
            .thenReturn(new PaginatedPunishmentsResult.NotFound("Player not found"));

        assertError(() -> controller.getPlayerPunishments(UUID, 1, 7, request), 404, PLAYER_NOT_FOUND_BODY);
    }

    @Test
    void getPlayerNotesFoundRendersPaginatedEnvelope() throws Exception {
        when(playerService.getPlayerNotes(any(), any(), anyInt(), anyInt()))
            .thenReturn(new PaginatedNotesResult.Found(List.of(NOTE), 1, 1, false));

        ResponseEntity<Map<String, Object>> response = controller.getPlayerNotes(UUID, 1, 7, request);

        assertEnvelope(response, 200,
            "{\"status\":200,\"notes\":[{\"id\":\"note-1\",\"text\":\"hi\",\"date\":\"1970-01-01T00:00:00.000Z\",\"kind\":\"NOTE\"}],"
                + "\"totalCount\":1,\"page\":1,\"hasMore\":false}");
    }

    @Test
    void getPlayerNotesNotFoundRendersFrozenErrorBody() throws Exception {
        when(playerService.getPlayerNotes(any(), any(), anyInt(), anyInt()))
            .thenReturn(new PaginatedNotesResult.NotFound("Player not found"));

        assertError(() -> controller.getPlayerNotes(UUID, 1, 7, request), 404, PLAYER_NOT_FOUND_BODY);
    }

    @Test
    void getPlayerReportsRendersReportsEnvelope() throws Exception {
        when(playerService.getPlayerReports(any(), any())).thenReturn(new PlayerReportsResult(List.of(
            new MinecraftReportView("R-1", "player", "Reporter", "reporter-uuid", UUID, "Byteful", "Flying",
                "Seen flying", "open", "high", Instant.EPOCH, List.of("staff-1"),
                List.of(new Ticket.ChatMessage("hello", Instant.EPOCH, "Byteful")), "/replay/abc"))));

        ResponseEntity<Map<String, Object>> response = controller.getPlayerReports(UUID, request);

        assertEnvelope(response, 200, "{\"status\":200,\"reports\":[{\"id\":\"R-1\",\"type\":\"player\","
            + "\"reporterName\":\"Reporter\",\"reporterUuid\":\"reporter-uuid\",\"reportedPlayerUuid\":\"" + UUID + "\","
            + "\"reportedPlayerName\":\"Byteful\",\"subject\":\"Flying\",\"content\":\"Seen flying\","
            + "\"status\":\"open\",\"priority\":\"high\",\"createdAt\":\"1970-01-01T00:00:00.000Z\","
            + "\"assignedTo\":[\"staff-1\"],\"chatMessages\":[{\"content\":\"hello\","
            + "\"timestamp\":\"1970-01-01T00:00:00.000Z\",\"sender\":\"Byteful\"}],\"replayUrl\":\"/replay/abc\"}]}");
    }

    @Test
    void pardonPardonedRendersSuccessEnvelope() throws Exception {
        when(playerService.pardonPlayer(any(), any(), any(), any(), any(), any()))
            .thenReturn(new PardonResult.Pardoned(true, 1, "Pardoned 1 punishment(s)"));

        ResponseEntity<Map<String, Object>> response = controller.pardonPlayer(
            new MinecraftPlayerController.PardonPlayerRequest("Byteful", null, null, true, null, null), request);

        assertEnvelope(response, 200,
            "{\"status\":200,\"success\":true,\"pardonedCount\":1,\"message\":\"Pardoned 1 punishment(s)\"}");
    }

    @Test
    void pardonPlayerNotFoundRendersFrozenErrorBody() throws Exception {
        when(playerService.pardonPlayer(any(), any(), any(), any(), any(), any()))
            .thenReturn(new PardonResult.PlayerNotFound("Player not found"));

        assertError(() -> controller.pardonPlayer(
            new MinecraftPlayerController.PardonPlayerRequest("Byteful", null, null, true, null, null), request),
            404, PLAYER_NOT_FOUND_BODY);
    }

    @Test
    void acknowledgeRendersSuccessEnvelope() throws Exception {
        when(playerService.acknowledgeNotifications(any(), any(AcknowledgeNotificationsRequest.class)))
            .thenReturn(new AcknowledgeResult("Acknowledged 1 notification(s)"));

        ResponseEntity<Map<String, Object>> response = notificationController.acknowledgeNotifications(
            new AcknowledgeNotificationsRequest(UUID, List.of("n-1"), null), request);

        assertEnvelope(response, 200,
            "{\"status\":200,\"success\":true,\"message\":\"Acknowledged 1 notification(s)\"}");
    }

    private void assertError(Executable call, int status, String expectedJson) throws Exception {
        BaseApplicationException error = assertThrows(BaseApplicationException.class, call);
        ResponseEntity<?> response = new GlobalExceptionHandler(new ProtobufErrorResponseWriter())
            .handleApplicationException(error, new MockHttpServletRequest("GET", RESTMappingV1.MINECRAFT_PLAYERS));
        assertEquals(status, response.getStatusCode().value());
        assertEquals(ApplicationJson.MAPPER.readTree(expectedJson), ApplicationJson.MAPPER.readTree(ApplicationJson.MAPPER.writeValueAsString(response.getBody())));
    }

    private void assertEnvelope(ResponseEntity<Map<String, Object>> response, int status, String expectedJson) throws Exception {
        assertEquals(status, response.getStatusCode().value());
        assertEquals(ApplicationJson.MAPPER.readTree(expectedJson), ApplicationJson.MAPPER.readTree(ApplicationJson.MAPPER.writeValueAsString(response.getBody())));
    }
}
