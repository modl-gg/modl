package gg.modl.minecraft.forge;

import gg.modl.minecraft.modded.adapter.compat.Ids;
import gg.modl.minecraft.modded.adapter.player.ProxyVerdictGuard;
import io.github._4drian3d.signedvelocity.shared.SignedConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.event.EventNetworkChannel;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

final class ForgeVerdicts {
    private static final String PROTOCOL_VERSION = "1";

    private ForgeVerdicts() {
    }

    static void listen() {
        ResourceLocation channel = Objects.requireNonNull(Ids.parse(SignedConstants.SIGNED_PLUGIN_CHANNEL));
        EventNetworkChannel verdicts = NetworkRegistry.newEventChannel(channel, () -> PROTOCOL_VERSION, version -> true, version -> true);
        verdicts.addListener(ForgeVerdicts::arrived);
    }

    private static void arrived(NetworkEvent event) {
        if (!(event instanceof NetworkEvent.ClientCustomPayloadEvent) || event instanceof NetworkEvent.ClientCustomPayloadLoginEvent) return;
        NetworkEvent.Context context = event.getSource().get();
        @Nullable ServerPlayer player = context.getSender();
        if (player == null) return;
        FriendlyByteBuf buffer = event.getPayload();
        byte[] payload = new byte[buffer.readableBytes()];
        buffer.getBytes(buffer.readerIndex(), payload);
        ProxyVerdictGuard.received(player, payload);
        context.setPacketHandled(true);
    }
}
