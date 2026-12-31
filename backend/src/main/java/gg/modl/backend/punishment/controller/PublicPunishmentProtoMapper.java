package gg.modl.backend.punishment.controller;

import gg.modl.backend.infrastructure.proto.ProtoMapperSupport;
import gg.modl.backend.punishment.dto.response.AppealInfoView;
import gg.modl.proto.modl.v1.PublicPunishmentAppealInfoResponse;
import java.time.Instant;

final class PublicPunishmentProtoMapper {

    private PublicPunishmentProtoMapper() {
    }

    static PublicPunishmentAppealInfoResponse toAppealInfo(AppealInfoView appealInfo) {
        PublicPunishmentAppealInfoResponse.Builder builder = PublicPunishmentAppealInfoResponse.newBuilder()
            .setId(ProtoMapperSupport.stringValue(appealInfo.id()))
            .setType(ProtoMapperSupport.stringValue(appealInfo.type()))
            .setActive(appealInfo.active())
            .setAppealable(appealInfo.appealable())
            .setCanAppeal(appealInfo.canAppeal())
            .setCodeRequired(appealInfo.codeRequired())
            .setPlayerUuid(ProtoMapperSupport.stringValue(appealInfo.playerUuid()));

        Instant issued = appealInfo.issued();
        if (issued != null) {
            builder.setIssued(issued.toEpochMilli());
        }
        Instant expires = appealInfo.expires();
        if (expires != null) {
            builder.setExpires(expires.toEpochMilli());
        }
        if (appealInfo.existingAppeal() != null) {
            builder.setExistingAppeal(ProtoMapperSupport.legacyStruct(appealInfo.existingAppeal()));
        }
        if (appealInfo.appealForm() != null) {
            builder.setAppealForm(ProtoMapperSupport.legacyStruct(appealInfo.appealForm()));
        }
        return builder.build();
    }
}
