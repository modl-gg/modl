package gg.modl.backend.punishment.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalString;

import gg.modl.backend.punishment.dto.response.PunishmentPreviewView;
import gg.modl.proto.modl.v1.PunishmentPreviewResponse;

public final class PunishmentPreviewProtoMapper {
    private PunishmentPreviewProtoMapper() {
    }

    public static PunishmentPreviewResponse toProto(PunishmentPreviewView preview) {
        PunishmentPreviewResponse.Builder builder = PunishmentPreviewResponse.newBuilder()
            .setStatus(preview.status())
            .setSuccess(preview.success())
            .setSingleSeverityPunishment(preview.singleSeverityPunishment())
            .setPermanentUntilUsernameChange(preview.permanentUntilUsernameChange())
            .setPermanentUntilSkinChange(preview.permanentUntilSkinChange())
            .setCanBeAltBlocking(preview.canBeAltBlocking())
            .setCanBeStatWiping(preview.canBeStatWiping())
            .setSocialPoints(preview.socialPoints())
            .setGameplayPoints(preview.gameplayPoints());

        setOptionalString(builder::setMessage, preview.message());
        setOptionalString(builder::setSocialStatus, preview.socialStatus());
        setOptionalString(builder::setGameplayStatus, preview.gameplayStatus());
        setOptionalString(builder::setOffenderStatus, preview.offenderStatus());
        setOptionalString(builder::setCategory, preview.category());

        if (preview.lenient() != null) {
            builder.setLenient(toProto(preview.lenient()));
        }
        if (preview.regular() != null) {
            builder.setRegular(toProto(preview.regular()));
        }
        if (preview.aggravated() != null) {
            builder.setAggravated(toProto(preview.aggravated()));
        }
        if (preview.singleSeverity() != null) {
            builder.setSingleSeverity(toProto(preview.singleSeverity()));
        }

        return builder.build();
    }

    private static PunishmentPreviewResponse.SeverityPreview toProto(PunishmentPreviewView.Severity preview) {
        PunishmentPreviewResponse.SeverityPreview.Builder builder =
            PunishmentPreviewResponse.SeverityPreview.newBuilder()
                .setPermanent(preview.permanent())
                .setPoints(preview.points())
                .setDurationMs(preview.durationMs())
                .setNewSocialPoints(preview.newSocialPoints())
                .setNewGameplayPoints(preview.newGameplayPoints());

        setOptionalString(builder::setSeverity, preview.severity());
        setOptionalString(builder::setDurationFormatted, preview.durationFormatted());
        setOptionalString(builder::setPunishmentType, preview.punishmentType());
        setOptionalString(builder::setNewSocialStatus, preview.newSocialStatus());
        setOptionalString(builder::setNewGameplayStatus, preview.newGameplayStatus());

        return builder.build();
    }
}
