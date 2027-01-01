package gg.modl.backend.player.controller;

import gg.modl.backend.punishment.dto.request.AddModificationRequest;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.dto.request.ReportReplyRequest;
import gg.modl.backend.player.address.LinkedAccountResponse;
import gg.modl.backend.punishment.dto.response.PunishmentPreviewView;
import gg.modl.backend.player.address.AccountLinkingService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.dto.response.LinkedBanView;
import gg.modl.backend.player.service.PlayerHistoryService;
import gg.modl.backend.player.service.PlayerService;
import gg.modl.backend.punishment.service.PunishmentEvidenceService;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.punishment.service.PunishmentLifecycleService;
import gg.modl.backend.punishment.service.PunishmentModificationAuthorizer;
import gg.modl.backend.punishment.service.PunishmentMutationService;
import gg.modl.backend.punishment.service.PunishmentQueryService;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.replay.service.PlayerReplayListingService;
import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.ConfirmAutomatedPunishmentRequest;
import gg.modl.proto.modl.v1.CreatePlayerNoteRequest;
import gg.modl.proto.modl.v1.ModifyPunishmentTicketsRequest;
import gg.modl.proto.modl.v1.PanelAddEvidenceRequest;
import gg.modl.proto.modl.v1.PanelAddModificationRequest;
import gg.modl.proto.modl.v1.PanelAddPunishmentNoteRequest;
import gg.modl.proto.modl.v1.PanelCreatePunishmentRequest;
import gg.modl.proto.modl.v1.PanelFindAndLinkAccountsResponse;
import gg.modl.proto.modl.v1.PanelLinkedAccountsResponse;
import gg.modl.proto.modl.v1.PanelLinkedBansResponse;
import gg.modl.proto.modl.v1.PlayerDetailResponse;
import gg.modl.proto.modl.v1.PlayerNotesPageResponse;
import gg.modl.proto.modl.v1.PlayerPunishmentsPageResponse;
import gg.modl.proto.modl.v1.PlayerReplaysResponse;
import gg.modl.proto.modl.v1.PlayerSearchResultsResponse;
import gg.modl.proto.modl.v1.PunishmentPreviewResponse;
import gg.modl.proto.modl.v1.PunishmentSearchResultsResponse;
import gg.modl.proto.modl.v1.SimpleResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import gg.modl.backend.punishment.controller.PunishmentPreviewProtoMapper;

@RestController
@RequestMapping(RESTMappingV1.PANEL_PLAYERS)
@RequiresPanelPermission(rule = PanelAccessRule.PLAYER_ACCESS)
@RequiredArgsConstructor
@Validated
public class PanelPlayerController {
    private static final SimpleResponse SUCCESS = SimpleResponse.newBuilder().setSuccess(true).build();

    private final PlayerService playerService;
    private final PlayerHistoryService playerHistoryService;
    private final IssuerNameResolver issuerNameResolver;
    private final PunishmentQueryService punishmentQueryService;
    private final PunishmentLifecycleService punishmentLifecycleService;
    private final PunishmentEvidenceService punishmentEvidenceService;
    private final PunishmentMutationService punishmentMutationService;
    private final AccountLinkingService accountLinkingService;
    private final PlayerReplayListingService playerReplayListingService;
    private final PunishmentModificationAuthorizer modificationAuthorizer;

    @GetMapping
    public ResponseEntity<PlayerSearchResultsResponse> searchPlayers(
        @RequestParam @Size(min = 2) String search
    ) {
        return ResponseEntity.ok(PanelPlayerProtoMapper.toPlayerSearchResults(
            playerService.searchPlayers(search)));
    }

    @GetMapping("/{uuid}")
    public ResponseEntity<PlayerDetailResponse> getPlayer(
        @PathVariable UUID uuid,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        return ResponseEntity.ok(PanelPlayerProtoMapper.toPlayerDetail(
            playerService.getPlayerDetails(server, uuid)));
    }

    @GetMapping("/{uuid}/notes")
    public ResponseEntity<PlayerNotesPageResponse> getNotes(
        @PathVariable UUID uuid,
        @RequestParam String cursor,
        HttpServletRequest request
    ) {
        return ResponseEntity.ok(PanelPlayerProtoMapper.toNotesPage(
            playerHistoryService.notes(RequestUtil.getRequestServer(request), uuid, cursor)));
    }

    @GetMapping("/{uuid}/punishments")
    public ResponseEntity<PlayerPunishmentsPageResponse> getPunishments(
        @PathVariable UUID uuid,
        @RequestParam String cursor,
        HttpServletRequest request
    ) {
        return ResponseEntity.ok(PanelPlayerProtoMapper.toPunishmentsPage(
            playerHistoryService.punishments(RequestUtil.getRequestServer(request), uuid, cursor)));
    }

    @PostMapping("/{uuid}/notes")
    @RequiresPanelPermission(PermissionService.PLAYER_NOTE)
    public ResponseEntity<SimpleResponse> addNote(
        @PathVariable UUID uuid,
        @RequestBody CreatePlayerNoteRequest addRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        PunishmentIssuer issuer = sessionIssuer(server, request);
        playerService.addNote(server, uuid, addRequest.getText(), issuer.name(), issuer.id());
        return ResponseEntity.ok(SUCCESS);
    }

    @PostMapping("/{uuid}/punishments")
    @RequiresPanelPermission(rule = PanelAccessRule.PERMIT_ALL)
    public ResponseEntity<SimpleResponse> createPunishment(
        @PathVariable UUID uuid,
        @RequestBody PanelCreatePunishmentRequest createRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        String email = RequestUtil.requireSessionEmail(request);

        CreatePunishmentRequest punishment = PanelPlayerProtoMapper.fromCreatePunishment(createRequest);
        PunishmentIssuer issuer = issuerNameResolver.panelIssuer(server, email);
        ReportReplyRequest reportReply = PanelPlayerProtoMapper.reportReplyOf(createRequest, issuer);
        punishmentLifecycleService.createPanelPunishment(server, uuid, email, issuer, punishment, reportReply);
        return ResponseEntity.ok(SUCCESS);
    }

    @PostMapping("/{uuid}/punishments/{punishmentId}/modifications")
    @RequiresPanelPermission(rule = PanelAccessRule.PUNISHMENT_MODIFICATION)
    public ResponseEntity<SimpleResponse> addModification(
        @PathVariable UUID uuid,
        @PathVariable String punishmentId,
        @RequestBody PanelAddModificationRequest modRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        AddModificationRequest modification = PanelPlayerProtoMapper.fromAddModification(modRequest, sessionIssuer(server, request));
        String staffEmail = RequestUtil.getSessionEmail(request);
        modificationAuthorizer.requirePermitted(server, staffEmail, modification);
        punishmentMutationService.addModification(
            server,
            uuid,
            punishmentId,
            modification,
            modificationAuthorizer.shorteningBy(server, staffEmail)
        );
        return ResponseEntity.ok(SUCCESS);
    }

    @PostMapping("/{uuid}/punishments/{punishmentId}/confirm")
    @RequiresPanelPermission(PermissionService.PUNISHMENT_MODIFY)
    public ResponseEntity<SimpleResponse> confirmAutomatedPunishment(
        @PathVariable UUID uuid,
        @PathVariable String punishmentId,
        @RequestBody ConfirmAutomatedPunishmentRequest confirmRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        punishmentMutationService.confirmAutomated(server, uuid, punishmentId, sessionIssuer(server, request),
            confirmRequest.hasReason() ? confirmRequest.getReason() : null);
        return ResponseEntity.ok(SUCCESS);
    }

    @GetMapping("/{uuid}/punishments/preview")
    public ResponseEntity<PunishmentPreviewResponse> previewPunishment(
        @PathVariable UUID uuid,
        @RequestParam int typeOrdinal,
        @RequestParam(required = false) String offenseLevel,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        PunishmentPreviewView preview = punishmentQueryService.previewPunishment(server, uuid.toString(), typeOrdinal, offenseLevel);
        return ResponseEntity.ok(PunishmentPreviewProtoMapper.toProto(preview));
    }

    @GetMapping("/punishments/{punishmentId}")
    public ResponseEntity<gg.modl.proto.modl.v1.PunishmentResponse> getPunishmentById(
        @PathVariable String punishmentId,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        return ResponseEntity.ok(PanelPlayerProtoMapper.toPunishment(
            punishmentQueryService.getPunishmentById(server, punishmentId)));
    }

    @GetMapping("/punishments/search")
    public ResponseEntity<PunishmentSearchResultsResponse> searchPunishments(
        @RequestParam @Size(min = 2) String q,
        @RequestParam(defaultValue = "false") boolean activeOnly,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        return ResponseEntity.ok(PanelPlayerProtoMapper.toPunishmentSearchResults(
            punishmentQueryService.searchPunishments(server, q, activeOnly)));
    }

    @PostMapping("/{uuid}/punishments/{punishmentId}/notes")
    @RequiresPanelPermission(PermissionService.PUNISHMENT_MODIFY_NOTE)
    public ResponseEntity<SimpleResponse> addPunishmentNote(
        @PathVariable UUID uuid,
        @PathVariable String punishmentId,
        @RequestBody PanelAddPunishmentNoteRequest noteRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        PunishmentIssuer issuer = sessionIssuer(server, request);
        punishmentEvidenceService.addPunishmentNote(
            server,
            uuid,
            punishmentId,
            noteRequest.getText(),
            issuer.name(),
            issuer.id()
        );
        return ResponseEntity.ok(SUCCESS);
    }

    @PostMapping("/{uuid}/punishments/{punishmentId}/evidence")
    @RequiresPanelPermission(PermissionService.PUNISHMENT_MODIFY_EVIDENCE)
    public ResponseEntity<SimpleResponse> addEvidence(
        @PathVariable UUID uuid,
        @PathVariable String punishmentId,
        @RequestBody PanelAddEvidenceRequest evidenceRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        punishmentEvidenceService.addEvidence(
            server,
            uuid,
            punishmentId,
            PanelPlayerProtoMapper.fromAddEvidence(evidenceRequest, sessionIssuer(server, request))
        );
        return ResponseEntity.ok(SUCCESS);
    }

    @PostMapping("/{uuid}/punishments/{punishmentId}/tickets")
    @RequiresPanelPermission(PermissionService.PUNISHMENT_MODIFY_TICKETS)
    public ResponseEntity<SimpleResponse> modifyPunishmentTickets(
        @PathVariable UUID uuid,
        @PathVariable String punishmentId,
        @RequestBody ModifyPunishmentTicketsRequest ticketRequest,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        punishmentMutationService.modifyPunishmentTickets(
            server,
            uuid,
            punishmentId,
            PanelPlayerProtoMapper.fromModifyTickets(ticketRequest, sessionIssuer(server, request)),
            RequestUtil.getSessionEmail(request)
        );
        return ResponseEntity.ok(SUCCESS);
    }

    @GetMapping("/{uuid}/linked")
    public ResponseEntity<PanelLinkedAccountsResponse> getLinkedAccounts(
        @PathVariable UUID uuid,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        List<LinkedAccountResponse> linkedAccounts = accountLinkingService.getLinkedAccounts(
            server,
            uuid
        );

        return ResponseEntity.ok(PanelPlayerProtoMapper.toLinkedAccounts(linkedAccounts));
    }

    @GetMapping("/{uuid}/replays")
    public ResponseEntity<PlayerReplaysResponse> getPlayerReplays(
        @PathVariable UUID uuid,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        return ResponseEntity.ok(PanelPlayerProtoMapper.toPlayerReplays(
            playerReplayListingService.listPlayerReplays(server, uuid.toString())));
    }

    @GetMapping("/punishments/{punishmentId}/linked-bans")
    public ResponseEntity<PanelLinkedBansResponse> getLinkedBans(
        @PathVariable String punishmentId,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        List<LinkedBanView> linkedBans = punishmentQueryService.getLinkedBansForParent(server, punishmentId);
        return ResponseEntity.ok(PanelPlayerProtoMapper.toLinkedBans(linkedBans));
    }

    @PostMapping("/{uuid}/find-linked")
    public ResponseEntity<PanelFindAndLinkAccountsResponse> findAndLinkAccounts(
        @PathVariable UUID uuid,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        AccountLinkingService.LinkingResult result = accountLinkingService.findAndLinkAccounts(
            server,
            uuid
        );

        return ResponseEntity.ok(PanelPlayerProtoMapper.toFindAndLinkResult(
            result.success(),
            result.message()
        ));
    }

    private PunishmentIssuer sessionIssuer(Server server, HttpServletRequest request) {
        return issuerNameResolver.panelIssuer(server, RequestUtil.getSessionEmail(request));
    }
}
