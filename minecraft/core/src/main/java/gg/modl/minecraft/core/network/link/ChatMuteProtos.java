package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.TextCut;
import gg.modl.proto.modl.v1.ChatMuteEntry;

import java.util.UUID;

public final class ChatMuteProtos {
    private static final String MUTE = "MUTE";
    private static final int MAX_TEXT = 256;
    private static final int MAX_NAME = 64;

    private ChatMuteProtos() {
    }

    static ChatMuteEntry toProto(UUID player, SimplePunishment mute) {
        ChatMuteEntry.Builder entry = ChatMuteEntry.newBuilder()
                .setMinecraftUuid(player.toString())
                .setPunishmentId(TextCut.cut(mute.getId(), MAX_NAME))
                .setTypeOrdinal(mute.getOrdinal())
                .setReason(TextCut.cut(mute.getDescription(), MAX_TEXT))
                .setMutesVoice(mute.mutesVoice());
        Long until = mute.getExpiration();
        if (until != null) entry.setUntilMs(until);
        Long issuedAt = mute.getIssuedAt();
        if (issuedAt != null) entry.setIssuedAtMs(issuedAt);
        String typeDescription = mute.getPlayerDescription();
        if (typeDescription != null) entry.setTypeDescription(TextCut.cut(typeDescription, MAX_TEXT));
        String issuerName = mute.getIssuerName();
        if (issuerName != null) entry.setIssuerName(TextCut.cut(issuerName, MAX_NAME));
        return entry.build();
    }

    public static SimplePunishment fromProto(ChatMuteEntry entry) {
        return new SimplePunishment(MUTE, MUTE, entry.hasUntilMs() ? (Long) entry.getUntilMs() : null, entry.getReason(),
                entry.getPunishmentId(), entry.getIssuerName().isEmpty() ? null : entry.getIssuerName(),
                entry.hasIssuedAtMs() ? (Long) entry.getIssuedAtMs() : null,
                entry.getTypeDescription().isEmpty() ? null : entry.getTypeDescription(), true, entry.getTypeOrdinal(),
                false, true, entry.getMutesVoice());
    }
}
