package gg.modl.minecraft.modded.adapter.mixin;

import gg.modl.minecraft.modded.adapter.compat.VerdictPayload;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public abstract class VerdictArrivalMixin {
    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",
            at = @At("HEAD"))
    private void modl$takeVerdictOnArrival(ChannelHandlerContext context, Packet<?> packet, CallbackInfo callback) {
        if (!(packet instanceof ServerboundCustomPayloadPacket custom)) return;
        if (!(((Connection) (Object) this).getPacketListener() instanceof ServerGamePacketListenerImpl listener)) return;
        VerdictPayload.arrived(listener.player, custom.payload());
    }
}
