package gg.modl.backend.player.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.emptyToNull;

import com.google.protobuf.Empty;
import gg.modl.backend.infrastructure.authorization.MemberAccessible;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.player.dto.response.PunishmentPreviewView;
import gg.modl.backend.player.dto.response.PunishmentView;
import gg.modl.backend.player.service.MinecraftPunishmentActions;
import gg.modl.backend.player.service.PunishmentLifecycleService;
import gg.modl.backend.player.service.PunishmentQueryService.PunishmentOperationResult;
import gg.modl.backend.player.service.PunishmentQueryService.PunishmentOperationStatus;
import gg.modl.backend.player.service.PunishmentQueryService;
import gg.modl.backend.player.service.StatWipeAcknowledgements;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.AddPunishmentEvidenceRequest;
import gg.modl.proto.modl.v1.AddPunishmentEvidenceResponse;
import gg.modl.proto.modl.v1.AddPunishmentNoteRequest;
import gg.modl.proto.modl.v1.AddPunishmentNoteResponse;
import gg.modl.proto.modl.v1.ChangePunishmentDurationRequest;
import gg.modl.proto.modl.v1.ChangePunishmentDurationResponse;
import gg.modl.proto.modl.v1.CreateEvidenceUploadTokenRequest;
import gg.modl.proto.modl.v1.CreatePunishmentRequest;
import gg.modl.proto.modl.v1.EvidenceUploadTokenResponse;
import gg.modl.proto.modl.v1.ModifyPunishmentTicketsRequest;
import gg.modl.proto.modl.v1.ModifyPunishmentTicketsResponse;
import gg.modl.proto.modl.v1.PardonPunishmentRequest;
import gg.modl.proto.modl.v1.PardonResponse;
import gg.modl.proto.modl.v1.PunishmentAcknowledgeRequest;
import gg.modl.proto.modl.v1.PunishmentAcknowledgeResponse;
import gg.modl.proto.modl.v1.PunishmentCreateResponse;
import gg.modl.proto.modl.v1.PunishmentDetailResponse;
import gg.modl.proto.modl.v1.PunishmentPreviewResponse;
import gg.modl.proto.modl.v1.RecentPunishmentsResponse;
import gg.modl.proto.modl.v1.StatWipeAcknowledgeRequest;
import gg.modl.proto.modl.v1.StatWipeAcknowledgeResponse;
import gg.modl.proto.modl.v1.TogglePunishmentOptionRequest;
import gg.modl.proto.modl.v1.TogglePunishmentOptionResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV3.PREFIX_MINECRAFT + "/punishments")
@RequiredArgsConstructor
@Validated
public class MinecraftPunishmentV3Controller {
    private static final int RECENT_PUNISHMENTS_MAX_HOURS = 8760;
    private static final int OK_STATUS = 200;
    private static final String PUNISHMENT_NOT_FOUND = "Punishment not found";

    private final PunishmentLifecycleService punishmentLifecycleService;
    private final StatWipeAcknowledgements statWipeAcknowledgements;
    private final PunishmentQueryService punishmentQueryService;
    private final MinecraftPunishmentActions punishmentActions;

    @GetMapping(value = "/preview", produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    public ResponseEntity<PunishmentPreviewResponse> previewPunishment(
        @RequestParam String playerUuid,
        @RequestParam int typeOrdinal,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        PunishmentPreviewView preview = punishmentQueryService.previewPunishment(server, playerUuid, typeOrdinal);

        return ResponseEntity.ok(PunishmentPreviewProtoMapper.toProto(preview));
    }

    @GetMapping(value = "/recent", produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    public ResponseEntity<RecentPunishmentsResponse> getRecentPunishments(
        @RequestParam(defaultValue = "48") @Min(1) @Max(RECENT_PUNISHMENTS_MAX_HOURS) int hours,
        HttpServletRequest httpRequest
    ) {
        validateRecentHours(hours);
        Server server = RequestUtil.getRequestServer(httpRequest);
        RecentPunishmentsResponse.Builder response = RecentPunishmentsResponse.newBuilder()
            .setStatus(OK_STATUS);
        punishmentQueryService.getRecentPunishments(server, hours).stream()
            .map(MinecraftPunishmentProtoMapper::toRecentPunishment)
            .forEach(response::addPunishments);

        return ResponseEntity.ok(response.build());
    }

    @GetMapping(value = "/{punishmentId}", produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    public ResponseEntity<PunishmentDetailResponse> getPunishmentById(
        @PathVariable String punishmentId,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        PunishmentView punishment = punishmentQueryService
            .getMinecraftPunishmentById(server, punishmentId)
            .orElseThrow(() -> new ResourceNotFoundException(PUNISHMENT_NOT_FOUND));

        return ResponseEntity.ok(PunishmentDetailResponse.newBuilder()
            .setStatus(OK_STATUS)
            .setPunishment(MinecraftPunishmentProtoMapper.toPunishmentDetail(punishment))
            .build());
    }

    @PostMapping(
        value = "/dynamic",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PunishmentCreateResponse> createPunishmentDynamic(
        @RequestBody @Valid CreatePunishmentRequest request,
        HttpServletRequest httpRequest
    ) {
        validateCreatePunishmentData(request);
        Server server = RequestUtil.getRequestServer(httpRequest);
        String punishmentId = punishmentLifecycleService.createMinecraftPunishment(
            server,
            MinecraftPunishmentProtoMapper.toLegacyCreatePunishmentRequest(request)
        );

        return ResponseEntity.ok(PunishmentCreateResponse.newBuilder()
            .setStatus(OK_STATUS)
            .setMessage("Punishment created")
            .setPunishmentId(punishmentId)
            .build());
    }

    @PostMapping(
        value = "/create",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<Empty> createPunishment(
        @RequestBody @Valid CreatePunishmentRequest request,
        HttpServletRequest httpRequest
    ) {
        validateCreatePunishmentData(request);
        Server server = RequestUtil.getRequestServer(httpRequest);
        punishmentLifecycleService.createMinecraftPunishment(server, MinecraftPunishmentProtoMapper.toLegacyCreatePunishmentRequest(request));
        return ResponseEntity.ok(Empty.getDefaultInstance());
    }

    @PostMapping(
        value = "/acknowledge",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PunishmentAcknowledgeResponse> acknowledgePunishment(
        @RequestBody @Valid PunishmentAcknowledgeRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        PunishmentOperationResult result = punishmentLifecycleService.acknowledgePunishment(
            server,
            UuidUtils.requireCanonical(request.getPlayerUuid()),
            request.getPunishmentId(),
            request.getSuccess()
        ).requireApplicable();

        return ResponseEntity.ok(PunishmentAcknowledgeResponse.newBuilder()
            .setStatus(OK_STATUS)
            .setMessage(result.message())
            .build());
    }

    @PostMapping(
        value = "/{punishmentId}/stat-wipe-acknowledge",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    @MemberAccessible
    public ResponseEntity<StatWipeAcknowledgeResponse> acknowledgeStatWipe(
        @PathVariable String punishmentId,
        @RequestBody @Valid StatWipeAcknowledgeRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        PunishmentOperationResult result = statWipeAcknowledgements.acknowledge(server, punishmentId,
                RequestUtil.getMinecraftCredential(httpRequest), request.hasServerName() ? request.getServerName() : null)
            .requireApplicable();

        return ResponseEntity.ok(StatWipeAcknowledgeResponse.newBuilder()
            .setStatus(OK_STATUS)
            .setSuccess(result.status() == PunishmentOperationStatus.SUCCESS)
            .setMessage(result.message())
            .build());
    }

    @PostMapping(
        value = "/{punishmentId}/duration",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<ChangePunishmentDurationResponse> changeDuration(
        @PathVariable String punishmentId,
        @RequestBody @Valid ChangePunishmentDurationRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        PunishmentOperationResult result = punishmentActions.changeDuration(
            server,
            punishmentId,
            request.hasNewDuration() ? request.getNewDuration() : null,
            emptyToNull(request.getIssuerName()),
            issuerOf(request.getIssuerId(), request.getConsole())
        ).requireApplicable();

        return ResponseEntity.ok(ChangePunishmentDurationResponse.newBuilder()
            .setStatus(OK_STATUS)
            .setSuccess(result.success())
            .setMessage(result.message())
            .build());
    }

    @PostMapping(
        value = "/{punishmentId}/toggle",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<TogglePunishmentOptionResponse> toggleOption(
        @PathVariable String punishmentId,
        @RequestBody @Valid TogglePunishmentOptionRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        PunishmentOperationResult result = punishmentActions.toggleOption(
            server,
            punishmentId,
            request.getOption(),
            request.getEnabled(),
            emptyToNull(request.getIssuerName()),
            issuerOf(request.getIssuerId(), request.getConsole())
        ).requireApplicable();

        return ResponseEntity.ok(TogglePunishmentOptionResponse.newBuilder()
            .setStatus(OK_STATUS)
            .setSuccess(result.success())
            .setMessage(result.message())
            .build());
    }

    @PostMapping(
        value = "/{punishmentId}/note",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<AddPunishmentNoteResponse> addNote(
        @PathVariable String punishmentId,
        @RequestBody @Valid AddPunishmentNoteRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        PunishmentOperationResult result = punishmentActions.addNote(
            server,
            punishmentId,
            request.getNote(),
            emptyToNull(request.getIssuerName()),
            issuerOf(request.getIssuerId(), request.getConsole())
        ).requireApplicable();

        return ResponseEntity.ok(AddPunishmentNoteResponse.newBuilder()
            .setStatus(OK_STATUS)
            .setSuccess(result.success())
            .setMessage(result.message())
            .build());
    }

    @PostMapping(
        value = "/{punishmentId}/evidence",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<AddPunishmentEvidenceResponse> addEvidence(
        @PathVariable String punishmentId,
        @RequestBody @Valid AddPunishmentEvidenceRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        PunishmentOperationResult result = punishmentActions.addEvidence(
            server,
            punishmentId,
            request.getEvidenceUrl(),
            emptyToNull(request.getIssuerName()),
            issuerOf(request.getIssuerId(), request.getConsole())
        ).requireApplicable();

        return ResponseEntity.ok(AddPunishmentEvidenceResponse.newBuilder()
            .setStatus(OK_STATUS)
            .setSuccess(result.success())
            .setMessage(result.message())
            .build());
    }

    @PostMapping(
        value = "/{punishmentId}/upload-token",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<EvidenceUploadTokenResponse> createUploadToken(
        @PathVariable String punishmentId,
        @RequestBody(required = false) @Valid CreateEvidenceUploadTokenRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        CreateEvidenceUploadTokenRequest effectiveRequest = request != null
            ? request
            : CreateEvidenceUploadTokenRequest.getDefaultInstance();
        String token = punishmentActions.createEvidenceUploadToken(
            server,
            punishmentId,
            emptyToNull(effectiveRequest.getIssuerName()),
            issuerOf(effectiveRequest.getIssuerId(), effectiveRequest.getConsole())
        ).orElseThrow(() -> new ResourceNotFoundException(PUNISHMENT_NOT_FOUND));

        return ResponseEntity.ok(EvidenceUploadTokenResponse.newBuilder()
            .setStatus(OK_STATUS)
            .setToken(token)
            .build());
    }

    @PostMapping(
        value = "/{punishmentId}/pardon",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<PardonResponse> pardonPunishment(
        @PathVariable String punishmentId,
        @RequestBody @Valid PardonPunishmentRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        PunishmentOperationResult result = punishmentActions.pardon(
            server,
            punishmentId,
            emptyToNull(request.getIssuerName()),
            issuerOf(request.getIssuerId(), request.getConsole()),
            request.hasReason() ? request.getReason() : null,
            request.hasExpectedType() ? request.getExpectedType() : null
        ).requireApplicable();

        boolean pardoned = result.status() == PunishmentOperationStatus.SUCCESS;
        return ResponseEntity.ok(PardonResponse.newBuilder()
            .setStatus(OK_STATUS)
            .setSuccess(pardoned)
            .setPardonedCount(pardoned ? 1 : 0)
            .setMessage(result.message())
            .build());
    }

    @PostMapping(
        value = "/{punishmentId}/tickets",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<ModifyPunishmentTicketsResponse> modifyTickets(
        @PathVariable String punishmentId,
        @RequestBody @Valid ModifyPunishmentTicketsRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        PunishmentOperationResult result = punishmentActions.modifyTickets(
            server,
            punishmentId,
            request.getAddTicketIdsList(),
            request.getRemoveTicketIdsList(),
            request.getModifyAssociatedTickets(),
            emptyToNull(request.getIssuerName()),
            issuerOf(request.getIssuerId(), request.getConsole())
        ).requireApplicable();

        return ResponseEntity.ok(ModifyPunishmentTicketsResponse.newBuilder()
            .setStatus(OK_STATUS)
            .setSuccess(result.success())
            .setMessage(result.message())
            .build());
    }

    private static MinecraftIssuer issuerOf(String issuerId, boolean console) {
        return MinecraftIssuer.of(emptyToNull(issuerId), console);
    }

    private void validateRecentHours(int hours) {
        if (hours < 1 || hours > RECENT_PUNISHMENTS_MAX_HOURS) {
            throw new ValidationException("hours must be between 1 and " + RECENT_PUNISHMENTS_MAX_HOURS);
        }
    }

    private void validateCreatePunishmentData(CreatePunishmentRequest request) {
        if (request.hasData()
            && request.getData().getFieldsCount() > RequestValidationLimits.PLAYER_PUNISHMENT_DATA_MAX_ENTRIES) {
            throw new ValidationException("data must contain no more than "
                + RequestValidationLimits.PLAYER_PUNISHMENT_DATA_MAX_ENTRIES + " entries");
        }
    }
}
