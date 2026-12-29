package gg.modl.minecraft.modded.adapter.mixin;

import com.mojang.authlib.GameProfile;
import gg.modl.minecraft.modded.adapter.login.ModdedLogins;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLoginPacketListenerImpl.class)
public abstract class LoginGateMixin {
    @Shadow
    @Final
    Connection connection;

    @Shadow
    @Final
    MinecraftServer server;

    @Shadow
    GameProfile gameProfile;

    @Shadow
    protected abstract GameProfile createFakeProfile(GameProfile original);

    @Inject(method = "handleAcceptedLogin", at = @At("HEAD"), cancellable = true)
    private void modl$holdLogin(CallbackInfo callback) {
        GameProfile profile = gameProfile.isComplete() ? gameProfile : createFakeProfile(gameProfile);
        if (ModdedLogins.holds((ServerLoginPacketListenerImpl) (Object) this, server, connection, profile)) callback.cancel();
    }
}
