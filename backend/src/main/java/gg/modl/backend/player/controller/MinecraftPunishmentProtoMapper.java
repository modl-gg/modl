package gg.modl.backend.player.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.longValue;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalEpochMillis;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalLong;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.stringValue;

import gg.modl.backend.infrastructure.proto.ProtoMapperSupport;
import gg.modl.backend.player.dto.request.MinecraftCreatePunishmentRequest;
import gg.modl.backend.player.dto.response.PunishmentStanding;
import gg.modl.backend.player.dto.response.PunishmentView;
import gg.modl.proto.modl.v1.CreatePunishmentRequest;
import gg.modl.proto.modl.v1.PunishmentDetailResponse;
import gg.modl.proto.modl.v1.RecentPunishmentsResponse;

final class MinecraftPunishmentProtoMapper {
    private MinecraftPunishmentProtoMapper() {
    }

    static PunishmentDetailResponse.PunishmentDetailEntry toPunishmentDetail(PunishmentView punishment) {
        PunishmentDetailResponse.PunishmentDetailEntry.Builder builder =
            PunishmentDetailResponse.PunishmentDetailEntry.newBuilder()
                .setPlayerName(stringValue(punishment.playerName()))
                .setPlayerUuid(stringValue(punishment.playerUuid()))
                .setId(stringValue(punishment.id()))
                .setIssuerName(stringValue(punishment.issuerName()))
                .setIssuedAt(longValue(punishment.issued()))
                .setType(stringValue(punishment.type()))
                .setTypeOrdinal(punishment.typeOrdinal());

        setOptionalLong(builder::setStartedAt, punishment.started());
        PunishmentStanding standing = punishment.standing();
        if (standing != null) {
            builder.setActive(standing.active());
            setOptionalEpochMillis(builder::setExpiresAt, standing.expires());
        }
        punishment.attachedTicketIds().forEach(builder::addAttachedTicketIds);
        builder.setData(ProtoMapperSupport.legacyStruct(punishment.releasedData()));
        punishment.modifications().forEach(modification -> builder
            .addModificationEntries(PunishmentEntryProto.modification(modification))
            .addModifications(PunishmentEntryProto.legacyModification(modification)));
        punishment.notes().forEach(note -> builder
            .addNoteEntries(PunishmentEntryProto.note(note))
            .addNotes(PunishmentEntryProto.legacyNote(note)));
        punishment.evidence().forEach(evidence -> builder
            .addEvidenceEntries(PunishmentEntryProto.evidence(evidence))
            .addEvidence(PunishmentEntryProto.legacyEvidence(evidence)));

        return builder.build();
    }

    static RecentPunishmentsResponse.RecentPunishment toRecentPunishment(PunishmentView punishment) {
        RecentPunishmentsResponse.RecentPunishment.Builder builder =
            RecentPunishmentsResponse.RecentPunishment.newBuilder()
                .setPlayerName(stringValue(punishment.playerName()))
                .setPlayerUuid(stringValue(punishment.playerUuid()))
                .setId(stringValue(punishment.id()))
                .setIssuerName(stringValue(punishment.issuerName()))
                .setIssued(longValue(punishment.issued()))
                .setType(stringValue(punishment.type()));

        setOptionalLong(builder::setStarted, punishment.started());
        builder.setTypeOrdinal(punishment.typeOrdinal());
        punishment.modifications().stream()
            .map(PunishmentEntryProto::modification)
            .forEach(builder::addModifications);
        punishment.notes().stream()
            .map(PunishmentEntryProto::note)
            .forEach(builder::addNotes);
        punishment.evidence().stream()
            .map(PunishmentEntryProto::evidence)
            .forEach(builder::addEvidence);
        punishment.attachedTicketIds().forEach(builder::addAttachedTicketIds);

        builder.setData(ProtoMapperSupport.legacyStruct(punishment.releasedData()));

        return builder.build();
    }

    static MinecraftCreatePunishmentRequest toLegacyCreatePunishmentRequest(
        CreatePunishmentRequest request
    ) {
        return new MinecraftCreatePunishmentRequest(
            request.getTargetUuid(),
            request.hasIssuerName() ? request.getIssuerName() : null,
            request.hasIssuerId() ? request.getIssuerId() : null,
            request.getTypeOrdinal(),
            request.hasReason() ? request.getReason() : null,
            request.hasDuration() ? request.getDuration() : null,
            request.hasData() ? ProtoMapperSupport.structToMap(request.getData()) : null,
            request.getNotesList(),
            request.getAttachedTicketIdsList(),
            request.hasSeverity() ? request.getSeverity() : null,
            request.hasStatus() ? request.getStatus() : null,
            request.getConsole()
        );
    }
}
