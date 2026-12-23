package gg.modl.backend.player.service;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalLong;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalString;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.stringValue;

import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.dto.response.SimplePunishmentView;
import gg.modl.proto.modl.v1.SimplePunishment;
import org.jspecify.annotations.Nullable;

public final class SimplePunishmentProto {
    private SimplePunishmentProto() {
    }

    public static SimplePunishment of(@Nullable SimplePunishmentView view) {
        if (view == null) {
            return SimplePunishment.getDefaultInstance();
        }

        SimplePunishment.Builder builder = SimplePunishment.newBuilder()
            .setType(stringValue(view.type()))
            .setDescription(stringValue(view.description()))
            .setId(stringValue(view.id()))
            .setStarted(view.started())
            .setOrdinal(view.ordinal())
            .setSilent(view.silent());

        setOptionalString(builder::setCategory, view.category());
        setOptionalLong(builder::setExpiration, view.expiration());
        setOptionalString(builder::setIssuerName, view.issuerName());
        setOptionalLong(builder::setIssuedAt, view.issuedAt());
        setOptionalString(builder::setPlayerDescription, view.playerDescription());
        if (ResolvedCategory.MUTE.name().equals(view.category())) {
            builder.setMutesChat(view.channels().chat()).setMutesVoice(view.channels().voice());
        }
        return builder.build();
    }
}
