package gg.modl.minecraft.modded.adapter.compat;

import gg.modl.minecraft.modded.adapter.player.ProxyVerdictGuard;
import io.github._4drian3d.signedvelocity.shared.SignedConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.Objects;

public final class VerdictPayload implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<VerdictPayload> TYPE =
            new CustomPacketPayload.Type<>(Objects.requireNonNull(Ids.parse(SignedConstants.SIGNED_PLUGIN_CHANNEL)));
    public static final StreamCodec<FriendlyByteBuf, VerdictPayload> CODEC = StreamCodec.of(
            (buffer, verdict) -> buffer.writeBytes(verdict.payload), VerdictPayload::read);

    private final byte[] payload;

    private VerdictPayload(byte[] payload) {
        this.payload = payload;
    }

    public static void arrived(ServerPlayer player, CustomPacketPayload payload) {
        if (payload instanceof VerdictPayload verdict) ProxyVerdictGuard.received(player, verdict.payload);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static VerdictPayload read(FriendlyByteBuf buffer) {
        byte[] payload = new byte[buffer.readableBytes()];
        buffer.readBytes(payload);
        return new VerdictPayload(payload);
    }
}
