package gg.modl.minecraft.modded.adapter.mixin;

import gg.modl.minecraft.modded.adapter.features.FeatureHooks;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
public abstract class MobMixin {
    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void modl$ignoreVanished(LivingEntity target, CallbackInfo callback) {
        if (target != null && !FeatureHooks.allowsTargeting(target)) callback.cancel();
    }
}
