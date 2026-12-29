package gg.modl.minecraft.modded.adapter.mixin;

import gg.modl.minecraft.modded.adapter.features.FeatureHooks;
import gg.modl.minecraft.modded.adapter.features.TrackedEntityHandle;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityMixin implements TrackedEntityHandle {
    @Shadow
    @Final
    private Entity entity;

    @Shadow
    public abstract void removePlayer(ServerPlayer player);

    @Shadow
    public abstract void updatePlayer(ServerPlayer player);

    @Inject(method = "updatePlayer", at = @At("HEAD"), cancellable = true)
    private void modl$hideFromViewer(ServerPlayer viewer, CallbackInfo callback) {
        if (!FeatureHooks.hides(viewer, entity)) return;
        removePlayer(viewer);
        callback.cancel();
    }

    @Override
    public void modl$refresh(ServerPlayer viewer) {
        updatePlayer(viewer);
    }
}
