package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.minecraft.api.EnforcementCategory;
import gg.modl.minecraft.api.Evidence;
import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.api.Note;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.request.AddPunishmentEvidenceRequest;
import gg.modl.minecraft.api.http.request.AddPunishmentNoteRequest;
import gg.modl.minecraft.api.http.request.ChangePunishmentDurationRequest;
import gg.modl.minecraft.api.http.request.ModifyPunishmentTicketsRequest;
import gg.modl.minecraft.api.http.request.PardonPunishmentRequest;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.api.http.request.StatWipeAcknowledgeRequest;
import gg.modl.minecraft.api.http.request.TogglePunishmentOptionRequest;
import gg.modl.minecraft.api.http.response.EvidenceUploadTokenResponse;
import gg.modl.minecraft.api.http.response.PunishmentCreateResponse;
import gg.modl.minecraft.api.http.response.PunishmentDetailResponse;
import gg.modl.minecraft.api.http.response.PunishmentPreviewResponse;
import gg.modl.minecraft.api.http.response.RecentPunishmentsResponse;
import gg.modl.minecraft.core.impl.http.WireTimestamps;
import com.google.protobuf.Struct;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class PunishmentProtoMapper {

    private PunishmentProtoMapper() {
    }

    public static gg.modl.proto.modl.v1.CreatePunishmentRequest toProto(PunishmentCreateRequest request) {
        gg.modl.proto.modl.v1.CreatePunishmentRequest.Builder builder =
            gg.modl.proto.modl.v1.CreatePunishmentRequest.newBuilder()
                .setTargetUuid(request.getTargetUuid())
                .setTypeOrdinal(request.getTypeOrdinal());

        if (request.getIssuerName() != null) builder.setIssuerName(request.getIssuerName());
        request.getIssuer().writeTo(builder::setIssuerId, builder::setConsole);
        if (request.getReason() != null) builder.setReason(request.getReason());
        if (request.getSeverity() != null) builder.setSeverity(request.getSeverity());
        if (request.getStatus() != null) builder.setStatus(request.getStatus());
        if (request.getDuration() != null) builder.setDuration(request.getDuration());
        if (request.getNotes() != null) builder.addAllNotes(request.getNotes());
        if (request.getAttachedTicketIds() != null) builder.addAllAttachedTicketIds(request.getAttachedTicketIds());
        if (request.getData() != null) builder.setData(ProtoConversions.mapToStruct(request.getData()));
        return builder.build();
    }

    public static gg.modl.proto.modl.v1.AddPunishmentNoteRequest toProto(AddPunishmentNoteRequest request) {
        gg.modl.proto.modl.v1.AddPunishmentNoteRequest.Builder builder =
            gg.modl.proto.modl.v1.AddPunishmentNoteRequest.newBuilder()
                .setNote(request.getNote());
        if (request.getIssuerName() != null) builder.setIssuerName(request.getIssuerName());
        request.getIssuer().writeTo(builder::setIssuerId, builder::setConsole);
        return builder.build();
    }

    public static gg.modl.proto.modl.v1.AddPunishmentEvidenceRequest toProto(AddPunishmentEvidenceRequest request) {
        gg.modl.proto.modl.v1.AddPunishmentEvidenceRequest.Builder builder =
            gg.modl.proto.modl.v1.AddPunishmentEvidenceRequest.newBuilder()
                .setEvidenceUrl(request.getEvidenceUrl());
        if (request.getIssuerName() != null) builder.setIssuerName(request.getIssuerName());
        request.getIssuer().writeTo(builder::setIssuerId, builder::setConsole);
        return builder.build();
    }

    public static gg.modl.proto.modl.v1.ChangePunishmentDurationRequest toProto(ChangePunishmentDurationRequest request) {
        gg.modl.proto.modl.v1.ChangePunishmentDurationRequest.Builder builder =
            gg.modl.proto.modl.v1.ChangePunishmentDurationRequest.newBuilder();
        if (request.getIssuerName() != null) builder.setIssuerName(request.getIssuerName());
        request.getIssuer().writeTo(builder::setIssuerId, builder::setConsole);
        if (request.getNewDuration() != null) builder.setNewDuration(request.getNewDuration());
        return builder.build();
    }

    public static gg.modl.proto.modl.v1.TogglePunishmentOptionRequest toProto(TogglePunishmentOptionRequest request) {
        gg.modl.proto.modl.v1.TogglePunishmentOptionRequest.Builder builder =
            gg.modl.proto.modl.v1.TogglePunishmentOptionRequest.newBuilder()
                .setOption(request.getOption())
                .setEnabled(request.isEnabled());
        if (request.getIssuerName() != null) builder.setIssuerName(request.getIssuerName());
        request.getIssuer().writeTo(builder::setIssuerId, builder::setConsole);
        return builder.build();
    }

    public static gg.modl.proto.modl.v1.ModifyPunishmentTicketsRequest toProto(ModifyPunishmentTicketsRequest request) {
        gg.modl.proto.modl.v1.ModifyPunishmentTicketsRequest.Builder builder =
            gg.modl.proto.modl.v1.ModifyPunishmentTicketsRequest.newBuilder()
                .setModifyAssociatedTickets(request.isModifyAssociatedTickets());
        if (request.getIssuerName() != null) builder.setIssuerName(request.getIssuerName());
        request.getIssuer().writeTo(builder::setIssuerId, builder::setConsole);
        if (request.getAddTicketIds() != null) builder.addAllAddTicketIds(request.getAddTicketIds());
        if (request.getRemoveTicketIds() != null) builder.addAllRemoveTicketIds(request.getRemoveTicketIds());
        return builder.build();
    }

    public static gg.modl.proto.modl.v1.PardonPunishmentRequest toProto(PardonPunishmentRequest request) {
        gg.modl.proto.modl.v1.PardonPunishmentRequest.Builder builder =
            gg.modl.proto.modl.v1.PardonPunishmentRequest.newBuilder();
        if (request.getIssuerName() != null) builder.setIssuerName(request.getIssuerName());
        request.getIssuer().writeTo(builder::setIssuerId, builder::setConsole);
        if (request.getReason() != null) builder.setReason(request.getReason());
        if (request.getExpectedType() != null) builder.setExpectedType(request.getExpectedType());
        return builder.build();
    }

    public static gg.modl.proto.modl.v1.StatWipeAcknowledgeRequest toProto(StatWipeAcknowledgeRequest request) {
        gg.modl.proto.modl.v1.StatWipeAcknowledgeRequest.Builder builder =
            gg.modl.proto.modl.v1.StatWipeAcknowledgeRequest.newBuilder()
                .setPunishmentId(request.getPunishmentId())
                .setSuccess(request.isSuccess());
        if (request.getServerName() != null) builder.setServerName(request.getServerName());
        return builder.build();
    }

    public static gg.modl.proto.modl.v1.CreateEvidenceUploadTokenRequest toUploadTokenRequest(String issuerName,
                                                                                            ActionIssuer issuer) {
        gg.modl.proto.modl.v1.CreateEvidenceUploadTokenRequest.Builder builder =
            gg.modl.proto.modl.v1.CreateEvidenceUploadTokenRequest.newBuilder();
        if (issuerName != null) builder.setIssuerName(issuerName);
        issuer.writeTo(builder::setIssuerId, builder::setConsole);
        return builder.build();
    }

    public static PunishmentCreateResponse toPunishmentCreateResponse(gg.modl.proto.modl.v1.PunishmentCreateResponse proto) {
        return new PunishmentCreateResponse(proto.getMessage(), proto.getPunishmentId(), proto.getStatus());
    }

    public static EvidenceUploadTokenResponse toUploadTokenResponse(gg.modl.proto.modl.v1.EvidenceUploadTokenResponse proto) {
        return new EvidenceUploadTokenResponse(ProtoConversions.emptyToNull(proto.getToken()), proto.getStatus());
    }

    public static PunishmentPreviewResponse toPreviewResponse(gg.modl.proto.modl.v1.PunishmentPreviewResponse proto) {
        return PunishmentPreviewResponse.builder()
            .message(proto.getMessage())
            .socialStatus(proto.getSocialStatus())
            .gameplayStatus(proto.getGameplayStatus())
            .offenderStatus(proto.getOffenderStatus())
            .category(proto.getCategory())
            .success(proto.getSuccess())
            .singleSeverityPunishment(proto.getSingleSeverityPunishment())
            .permanentUntilUsernameChange(proto.getPermanentUntilUsernameChange())
            .permanentUntilSkinChange(proto.getPermanentUntilSkinChange())
            .canBeAltBlocking(proto.getCanBeAltBlocking())
            .canBeStatWiping(proto.getCanBeStatWiping())
            .status(proto.getStatus())
            .socialPoints(proto.getSocialPoints())
            .gameplayPoints(proto.getGameplayPoints())
            .lenient(proto.hasLenient() ? toSeverityPreview(proto.getLenient()) : null)
            .regular(proto.hasRegular() ? toSeverityPreview(proto.getRegular()) : null)
            .aggravated(proto.hasAggravated() ? toSeverityPreview(proto.getAggravated()) : null)
            .singleSeverity(proto.hasSingleSeverity() ? toSeverityPreview(proto.getSingleSeverity()) : null)
            .build();
    }

    private static PunishmentPreviewResponse.SeverityPreview toSeverityPreview(
        gg.modl.proto.modl.v1.PunishmentPreviewResponse.SeverityPreview proto) {
        return PunishmentPreviewResponse.SeverityPreview.builder()
            .severity(proto.getSeverity())
            .durationFormatted(proto.getDurationFormatted())
            .punishmentType(proto.getPunishmentType())
            .newSocialStatus(proto.getNewSocialStatus())
            .newGameplayStatus(proto.getNewGameplayStatus())
            .permanent(proto.getPermanent())
            .points(proto.getPoints())
            .newSocialPoints(proto.getNewSocialPoints())
            .newGameplayPoints(proto.getNewGameplayPoints())
            .durationMs(proto.getDurationMs())
            .build();
    }

    public static PunishmentDetailResponse toDetailResponse(gg.modl.proto.modl.v1.PunishmentDetailResponse proto) {
        gg.modl.proto.modl.v1.PunishmentDetailResponse.PunishmentDetailEntry entry = proto.getPunishment();

        PunishmentDetailResponse.PunishmentDetail detail = PunishmentDetailResponse.PunishmentDetail.builder()
            .id(entry.getId())
            .playerUuid(entry.getPlayerUuid())
            .playerName(ProtoConversions.emptyToNull(entry.getPlayerName()))
            .issuerName(entry.getIssuerName())
            .issued(ProtoConversions.instantFromMillis(entry.getIssuedAt()))
            .started(entry.hasStartedAt() ? ProtoConversions.instantFromMillis(entry.getStartedAt()) : null)
            .active(entry.getActive())
            .expires(entry.hasExpiresAt() ? ProtoConversions.instantFromMillis(entry.getExpiresAt()) : null)
            .type(entry.getType())
            .typeOrdinal(entry.getTypeOrdinal())
            .data(ProtoConversions.structToMap(entry.getData()))
            .modifications(detailEntries(entry.getModificationEntriesList(), PlayerProtoMapper::toModification,
                entry.getModificationsList(), PunishmentProtoMapper::toDetailModification))
            .notes(detailEntries(entry.getNoteEntriesList(), PlayerProtoMapper::toNote,
                entry.getNotesList(), PunishmentProtoMapper::toDetailNote))
            .evidence(detailEntries(entry.getEvidenceEntriesList(), PlayerProtoMapper::toEvidence,
                entry.getEvidenceList(), PunishmentProtoMapper::toDetailEvidence))
            .attachedTicketIds(new ArrayList<>(entry.getAttachedTicketIdsList()))
            .channels(PlayerProtoMapper.muteSlots(entry.getChannelsList()))
            .voiceChoice(entry.hasVoiceMute() ? entry.getVoiceMute() : null)
            .category(EnforcementCategory.fromWire(entry.getEffectiveCategory()))
            .build();

        return new PunishmentDetailResponse(detail, proto.getStatus());
    }

    private static <T, E> List<T> detailEntries(List<E> typed, Function<E, T> fromTyped,
                                                List<Struct> legacy, Function<Map<String, Object>, T> fromLegacy) {
        List<T> entries = new ArrayList<>();
        if (!typed.isEmpty()) {
            typed.forEach(entry -> entries.add(fromTyped.apply(entry)));
        } else {
            legacy.forEach(entry -> entries.add(fromLegacy.apply(ProtoConversions.structToMap(entry))));
        }
        return entries;
    }

    static Modification toDetailModification(Map<String, Object> fields) {
        Object type = fields.get("type");
        return new Modification(
            type instanceof String ? Modification.Type.fromName((String) type) : null,
            detailText(fields, "issuerName"),
            wireDate(fields.get("date")),
            detailNumber(fields, "effectiveDuration"),
            ProtoConversions.emptyToNull(detailText(fields, "reason")),
            detailText(fields, "issuerId"),
            detailText(fields, "appealTicketId"));
    }

    static Note toDetailNote(Map<String, Object> fields) {
        return new Note(
            ProtoConversions.nullToEmpty(detailText(fields, "text")),
            wireDate(fields.get("date")),
            detailText(fields, "issuerName"),
            detailText(fields, "issuerId"));
    }

    static Evidence toDetailEvidence(Map<String, Object> fields) {
        return new Evidence(
            detailText(fields, "text"),
            detailText(fields, "url"),
            ProtoConversions.nullToEmpty(detailText(fields, "type")),
            detailText(fields, "uploadedBy"),
            wireDate(fields.get("uploadedAt")),
            detailText(fields, "fileName"),
            detailText(fields, "fileType"),
            detailNumber(fields, "fileSize"));
    }

    private static @Nullable String detailText(Map<String, Object> fields, String key) {
        Object value = fields.get(key);
        return value instanceof String ? (String) value : null;
    }

    private static @Nullable Long detailNumber(Map<String, Object> fields, String key) {
        Object value = fields.get(key);
        return value instanceof Number ? Long.valueOf(((Number) value).longValue()) : null;
    }

    private static @Nullable Instant wireDate(@Nullable Object date) {
        if (date instanceof Number) return Instant.ofEpochMilli(((Number) date).longValue());
        return date instanceof String ? WireTimestamps.parse((String) date) : null;
    }

    public static RecentPunishmentsResponse toRecentResponse(gg.modl.proto.modl.v1.RecentPunishmentsResponse proto) {
        List<RecentPunishmentsResponse.RecentPunishment> punishments = new ArrayList<>();
        proto.getPunishmentsList().forEach(p -> punishments.add(toRecentPunishment(p)));
        return new RecentPunishmentsResponse(punishments, proto.getStatus());
    }

    private static RecentPunishmentsResponse.RecentPunishment toRecentPunishment(
        gg.modl.proto.modl.v1.RecentPunishmentsResponse.RecentPunishment proto) {
        List<Modification> modifications = new ArrayList<>();
        proto.getModificationsList().forEach(m -> modifications.add(PlayerProtoMapper.toModification(m)));

        List<Note> notes = new ArrayList<>();
        proto.getNotesList().forEach(n -> notes.add(PlayerProtoMapper.toNote(n)));

        List<Evidence> evidence = new ArrayList<>();
        proto.getEvidenceList().forEach(e -> evidence.add(PlayerProtoMapper.toEvidence(e)));

        return RecentPunishmentsResponse.RecentPunishment.builder()
            .playerName(ProtoConversions.emptyToNull(proto.getPlayerName()))
            .playerUuid(proto.getPlayerUuid())
            .id(proto.getId())
            .issuerName(proto.getIssuerName())
            .issued(ProtoConversions.instantFromMillis(proto.getIssued()))
            .started(proto.hasStarted() ? ProtoConversions.instantFromMillis(proto.getStarted()) : null)
            .type(proto.getType())
            .typeOrdinal(proto.hasTypeOrdinal() ? proto.getTypeOrdinal() : null)
            .modifications(modifications)
            .notes(notes)
            .evidence(evidence)
            .attachedTicketIds(new ArrayList<>(proto.getAttachedTicketIdsList()))
            .data(proto.hasData() ? ProtoConversions.structToMap(proto.getData()) : null)
            .channels(PlayerProtoMapper.muteSlots(proto.getChannelsList()))
            .voiceChoice(proto.hasVoiceMute() ? proto.getVoiceMute() : null)
            .category(EnforcementCategory.fromWire(proto.getEffectiveCategory()))
            .build();
    }
}
