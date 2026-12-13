package gg.modl.minecraft.fabric.compat;

import gg.modl.minecraft.fabric.player.ProxyVerdictGuard;
import io.github._4drian3d.signedvelocity.shared.SignedConstants;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

public final class VerdictPayloads {
    private static final CustomPacketPayload.Type<Verdict> TYPE =
            new CustomPacketPayload.Type<>(Objects.requireNonNull(Ids.parse(SignedConstants.SIGNED_PLUGIN_CHANNEL)));
    private static final StreamCodec<FriendlyByteBuf, Verdict> CODEC = StreamCodec.of(
            (buffer, verdict) -> buffer.writeBytes(verdict.payload), VerdictPayloads::read);

    private VerdictPayloads() {
    }

    public static void listen() {
        PlayPayloads.serverbound().register(TYPE, CODEC);
        ServerPlayNetworking.registerGlobalReceiver(TYPE,
                (verdict, context) -> ProxyVerdictGuard.received(context.player(), verdict.payload));
    }

    private static Verdict read(FriendlyByteBuf buffer) {
        byte[] payload = new byte[buffer.readableBytes()];
        buffer.readBytes(payload);
        return new Verdict(payload);
    }

    private static final class Verdict implements CustomPacketPayload {
        private final byte[] payload;

        private Verdict(byte[] payload) {
            this.payload = payload;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
