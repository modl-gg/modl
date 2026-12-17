package gg.modl.minecraft.modded.adapter.mixin;

import gg.modl.minecraft.modded.adapter.features.FeatureHooks;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PacketGuardMixin {
    private static final String ON_SERVER_THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";

    @Shadow
    public ServerPlayer player;

    @Inject(method = "handleContainerClick", at = @At(value = "INVOKE", target = ON_SERVER_THREAD, shift = At.Shift.AFTER),
            cancellable = true)
    private void modl$guardContainerClick(ServerboundContainerClickPacket packet, CallbackInfo callback) {
        if (FeatureHooks.allowsInventoryChange(player)) return;
        callback.cancel();
        player.containerMenu.sendAllDataToRemote();
    }

    @Inject(method = "handleSetCreativeModeSlot", at = @At(value = "INVOKE", target = ON_SERVER_THREAD, shift = At.Shift.AFTER),
            cancellable = true)
    private void modl$guardCreativeSlot(ServerboundSetCreativeModeSlotPacket packet, CallbackInfo callback) {
        if (FeatureHooks.allowsInventoryChange(player)) return;
        callback.cancel();
        player.containerMenu.sendAllDataToRemote();
    }

    @Inject(method = "handlePlayerAction", at = @At(value = "INVOKE", target = ON_SERVER_THREAD, shift = At.Shift.AFTER),
            cancellable = true)
    private void modl$guardItemDrop(ServerboundPlayerActionPacket packet, CallbackInfo callback) {
        ServerboundPlayerActionPacket.Action action = packet.getAction();
        boolean drop = action == ServerboundPlayerActionPacket.Action.DROP_ITEM
                || action == ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS;
        if (!drop || FeatureHooks.allowsItemDrop(player)) return;
        callback.cancel();
        player.containerMenu.sendAllDataToRemote();
    }
}
