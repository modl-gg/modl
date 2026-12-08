package gg.modl.backend.player.controller;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.dto.request.OnlinePlayerPage;
import gg.modl.backend.player.dto.response.CreateNoteResult;
import gg.modl.backend.player.dto.response.LinkedAccountsResult;
import gg.modl.backend.player.dto.response.PaginatedNotesResult;
import gg.modl.backend.player.dto.response.PaginatedPunishmentsResult;
import gg.modl.backend.player.dto.response.PardonResult;
import gg.modl.backend.player.dto.response.PlayerFetchResult;
import gg.modl.backend.player.dto.response.LoginCheckResult;
import gg.modl.backend.player.dto.response.PlayerJoinResult;
import gg.modl.backend.player.dto.response.PlayerLookupResult;
import gg.modl.backend.player.dto.response.PlayerProfileResult;
import gg.modl.backend.player.service.MinecraftLogin;
import gg.modl.backend.player.service.MinecraftPlayerService;
import gg.modl.backend.player.service.PlayerLoginService;
import gg.modl.backend.player.service.PlayerLookupService;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.CreatePlayerNoteRequest;
import gg.modl.proto.modl.v1.LinkedAccountsResponse;
import gg.modl.proto.modl.v1.OnlinePlayersResponse;
import gg.modl.proto.modl.v1.PaginatedNotesResponse;
import gg.modl.proto.modl.v1.PaginatedPunishmentsResponse;
import gg.modl.proto.modl.v1.PardonPlayerRequest;
import gg.modl.proto.modl.v1.PardonResponse;
import gg.modl.proto.modl.v1.PlayerDisconnectRequest;
import gg.modl.proto.modl.v1.PlayerGetResponse;
import gg.modl.proto.modl.v1.PlayerJoinResponse;
import gg.modl.proto.modl.v1.PlayerLoginCheckResponse;
import gg.modl.proto.modl.v1.PlayerLoginRequest;
import gg.modl.proto.modl.v1.PlayerLookupRequest;
import gg.modl.proto.modl.v1.PlayerLookupResponse;
import gg.modl.proto.modl.v1.PlayerNameResponse;
import gg.modl.proto.modl.v1.PlayerNoteCreateResponse;
import gg.modl.proto.modl.v1.PlayerProfileResponse;
import gg.modl.proto.modl.v1.ReportsResponse;
import gg.modl.proto.modl.v1.SimpleResponse;
import gg.modl.proto.modl.v1.UpdatePlayerServerRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV3.PREFIX_MINECRAFT + "/players")
@RequiredArgsConstructor
public class MinecraftPlayerV3Controller {
    private final MinecraftPlayerService minecraftPlayerService;
    private final PlayerLoginService playerLoginService;
    private final PlayerLookupService playerLookupService;

    @PostMapping(
        value = "/login-check",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PlayerLoginCheckResponse> loginCheck(
        @RequestBody @Valid PlayerLoginRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        LoginCheckResult result = playerLoginService.check(server, minecraftLogin(request));
        return ResponseEntity.ok(MinecraftPlayerProtoMapper.toLoginCheckResponse(result));
    }

    @PostMapping(
        value = "/join",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PlayerJoinResponse> join(
        @RequestBody @Valid PlayerLoginRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        PlayerJoinResult result = playerLoginService.join(server, minecraftLogin(request));
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
            .body(MinecraftPlayerProtoMapper.toPlayerJoinResponse(result));
    }

    @PostMapping(
        value = "/disconnect",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<SimpleResponse> disconnect(
        @RequestBody @Valid PlayerDisconnectRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        playerLoginService.disconnect(server, UuidUtils.requireCanonical(request.getMinecraftUuid()).toString(),
            request.hasSessionStartedAt() ? Instant.ofEpochMilli(request.getSessionStartedAt()) : null);
        return ResponseEntity.ok(MinecraftPlayerProtoMapper.toSimpleResponse(true));
    }

    private static MinecraftLogin minecraftLogin(PlayerLoginRequest request) {
        return MinecraftLogin.of(
            UuidUtils.requireCanonical(request.getMinecraftUuid()),
            request.getUsername(),
            request.hasIpAddress() ? request.getIpAddress() : null,
            request.hasSkinHash() ? request.getSkinHash() : null,
            request.hasServerName() ? request.getServerName() : null);
    }

    @PostMapping(
        value = "/update-server",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<SimpleResponse> updateServer(
        @RequestBody @Valid UpdatePlayerServerRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        boolean success = minecraftPlayerService.updateServer(
            server,
            request.getMinecraftUuid(),
            request.getServerName()
        ).success();

        return ResponseEntity.ok(MinecraftPlayerProtoMapper.toSimpleResponse(success));
    }

    @GetMapping(
        value = "/online",
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<OnlinePlayersResponse> getOnlinePlayers(
        @RequestParam(required = false) @Nullable String cursor,
        @RequestParam(required = false) @Nullable Integer limit,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        return ResponseEntity.ok(MinecraftPlayerProtoMapper.toOnlinePlayersResponse(
            minecraftPlayerService.getOnlinePlayers(server, OnlinePlayerPage.of(cursor, limit))
        ));
    }

    @GetMapping(
        value = "/{uuid}",
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PlayerProfileResponse> getPlayerByUuid(
        @PathVariable String uuid,
        @RequestParam(required = false) Integer punishmentLimit,
        @RequestParam(required = false) Integer noteLimit,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        return switch (playerLookupService.getPlayerByUuid(server, uuid, punishmentLimit, noteLimit)) {
            case PlayerProfileResult.Found found ->
                ResponseEntity.ok(MinecraftPlayerProtoMapper.toPlayerProfileResponse(found.profile()));
            case PlayerProfileResult.NotFound notFound -> throw new ResourceNotFoundException(notFound.message());
        };
    }

    @GetMapping(
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PlayerGetResponse> getPlayerByQuery(
        @RequestParam(required = false) String minecraftUuid,
        @RequestParam(defaultValue = "true") boolean queryMojang,
        HttpServletRequest httpRequest
    ) {
        requireNotBlank(minecraftUuid, "minecraftUuid parameter required");
        Server server = RequestUtil.getRequestServer(httpRequest);
        return switch (playerLookupService.getPlayerByMinecraftUuid(server, minecraftUuid, queryMojang)) {
            case PlayerFetchResult.Found found ->
                ResponseEntity.ok(MinecraftPlayerProtoMapper.toPlayerGetResponse(found));
            case PlayerFetchResult.NotFound notFound -> throw new ResourceNotFoundException(notFound.message());
            case PlayerFetchResult.InvalidRequest invalid -> throw new ValidationException(invalid.message());
        };
    }

    @GetMapping(
        value = "/by-name",
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PlayerNameResponse> getPlayerByUsername(
        @RequestParam(required = false) String username,
        @RequestParam(defaultValue = "true") boolean queryMojang,
        HttpServletRequest httpRequest
    ) {
        requireNotBlank(username, "username parameter required");
        Server server = RequestUtil.getRequestServer(httpRequest);
        return switch (playerLookupService.getPlayerByUsername(server, username, queryMojang)) {
            case PlayerFetchResult.Found found ->
                ResponseEntity.ok(MinecraftPlayerProtoMapper.toPlayerNameResponse(found));
            case PlayerFetchResult.NotFound notFound -> throw new ResourceNotFoundException(notFound.message());
            case PlayerFetchResult.InvalidRequest invalid -> throw new ValidationException(invalid.message());
        };
    }

    @PostMapping(
        value = "/lookup",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PlayerLookupResponse> lookupPlayer(
        @RequestBody @Valid PlayerLookupRequest request,
        HttpServletRequest httpRequest
    ) {
        requireNotBlank(request.getQuery(), "query is required");
        Server server = RequestUtil.getRequestServer(httpRequest);
        return switch (playerLookupService.lookupPlayer(server, request.getQuery(), shouldQueryMojang(request))) {
            case PlayerLookupResult.Found found ->
                ResponseEntity.ok(MinecraftPlayerProtoMapper.toPlayerLookupResponse(found));
            case PlayerLookupResult.NotFound notFound -> throw new ResourceNotFoundException(notFound.message());
        };
    }

    @PostMapping(
        value = "/lookup-profile",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PlayerProfileResponse> lookupProfile(
        @RequestBody @Valid PlayerLookupRequest request,
        @RequestParam(required = false) Integer punishmentLimit,
        @RequestParam(required = false) Integer noteLimit,
        HttpServletRequest httpRequest
    ) {
        requireNotBlank(request.getQuery(), "query is required");
        Server server = RequestUtil.getRequestServer(httpRequest);
        return switch (playerLookupService.lookupProfile(
            server,
            request.getQuery(),
            shouldQueryMojang(request),
            punishmentLimit,
            noteLimit
        )) {
            case PlayerProfileResult.Found found ->
                ResponseEntity.ok(MinecraftPlayerProtoMapper.toPlayerProfileResponse(found.profile()));
            case PlayerProfileResult.NotFound notFound -> throw new ResourceNotFoundException(notFound.message());
        };
    }

    @PostMapping(
        value = "/{uuid}/notes",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PlayerNoteCreateResponse> createPlayerNote(
        @PathVariable String uuid,
        @RequestBody @Valid CreatePlayerNoteRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        MinecraftIssuer issuer = MinecraftIssuer.of(request.hasIssuerId() ? request.getIssuerId() : null, request.getConsole());
        PlayerNoteKind kind = PlayerNoteKind.require(PlayerNoteKindProto.fromProto(request.getKind()));
        CreateNoteResult result = minecraftPlayerService.createNote(
            server,
            uuid,
            kind,
            request.getText(),
            request.hasIssuerName() ? request.getIssuerName() : null,
            issuer
        );
        return switch (result) {
            case CreateNoteResult.Created created ->
                ResponseEntity.ok(MinecraftPlayerProtoMapper.toPlayerNoteCreateResponse(created));
            case CreateNoteResult.NotFound notFound -> throw new ResourceNotFoundException(notFound.message());
        };
    }

    @GetMapping(
        value = "/{uuid}/linked-accounts",
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<LinkedAccountsResponse> getLinkedAccounts(
        @PathVariable String uuid,
        @RequestParam(required = false) @Min(RequestValidationLimits.PAGINATION_PAGE_MIN) Integer page,
        @RequestParam(required = false) @Min(RequestValidationLimits.PAGINATION_LIMIT_MIN) @Max(RequestValidationLimits.PAGINATION_LIMIT_MAX) Integer limit,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        return switch (playerLookupService.getLinkedAccounts(server, uuid, page, limit)) {
            case LinkedAccountsResult.Found found ->
                ResponseEntity.ok(MinecraftPlayerProtoMapper.toLinkedAccountsResponse(found));
            case LinkedAccountsResult.NotFound notFound -> throw new ResourceNotFoundException(notFound.message());
        };
    }

    @GetMapping(
        value = "/{uuid}/punishments",
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PaginatedPunishmentsResponse> getPlayerPunishments(
        @PathVariable String uuid,
        @RequestParam(defaultValue = "1") @Min(RequestValidationLimits.PAGINATION_PAGE_MIN) int page,
        @RequestParam(defaultValue = "7") @Min(RequestValidationLimits.PAGINATION_LIMIT_MIN) @Max(RequestValidationLimits.PAGINATION_LIMIT_MAX) int limit,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        return switch (minecraftPlayerService.getPlayerPunishments(server, uuid, page, limit)) {
            case PaginatedPunishmentsResult.Found found ->
                ResponseEntity.ok(MinecraftPlayerProtoMapper.toPaginatedPunishmentsResponse(found));
            case PaginatedPunishmentsResult.NotFound notFound -> throw new ResourceNotFoundException(notFound.message());
        };
    }

    @GetMapping(
        value = "/{uuid}/notes",
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PaginatedNotesResponse> getPlayerNotes(
        @PathVariable String uuid,
        @RequestParam(defaultValue = "1") @Min(RequestValidationLimits.PAGINATION_PAGE_MIN) int page,
        @RequestParam(defaultValue = "7") @Min(RequestValidationLimits.PAGINATION_LIMIT_MIN) @Max(RequestValidationLimits.PAGINATION_LIMIT_MAX) int limit,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        return switch (minecraftPlayerService.getPlayerNotes(server, uuid, page, limit)) {
            case PaginatedNotesResult.Found found ->
                ResponseEntity.ok(MinecraftPlayerProtoMapper.toPaginatedNotesResponse(found));
            case PaginatedNotesResult.NotFound notFound -> throw new ResourceNotFoundException(notFound.message());
        };
    }

    @GetMapping(
        value = "/{uuid}/reports",
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<ReportsResponse> getPlayerReports(
        @PathVariable String uuid,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        return ResponseEntity.ok(MinecraftPlayerProtoMapper.toReportsResponse(minecraftPlayerService.getPlayerReports(server, uuid)));
    }

    @PostMapping(
        value = "/pardon",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PardonResponse> pardonPlayer(
        @RequestBody @Valid PardonPlayerRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        PardonResult result = minecraftPlayerService.pardonPlayer(
            server,
            request.getPlayerName(),
            request.hasPunishmentType() ? request.getPunishmentType() : null,
            request.hasIssuerName() ? request.getIssuerName() : null,
            MinecraftIssuer.of(request.hasIssuerId() ? request.getIssuerId() : null, request.getConsole()),
            request.hasReason() ? request.getReason() : null
        );
        return switch (result) {
            case PardonResult.Pardoned pardoned -> ResponseEntity.ok(MinecraftPlayerProtoMapper.toPardonResponse(pardoned));
            case PardonResult.PlayerNotFound notFound -> throw new ResourceNotFoundException(notFound.message());
        };
    }

    private static boolean shouldQueryMojang(PlayerLookupRequest request) {
        return !request.hasQueryMojang() || request.getQueryMojang();
    }

    private static void requireNotBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(message);
        }
    }
}
