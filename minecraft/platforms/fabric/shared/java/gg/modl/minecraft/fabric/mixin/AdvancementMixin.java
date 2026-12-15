package gg.modl.minecraft.fabric.mixin;

import gg.modl.minecraft.fabric.features.FeatureHooks;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerAdvancements.class)
public abstract class AdvancementMixin {
    @Shadow
    private ServerPlayer player;

    @Inject(method = "award", at = @At("HEAD"))
    private void modl$startAward(CallbackInfoReturnable<Boolean> callback) {
        FeatureHooks.awarding(player);
    }

    @Inject(method = "award", at = @At("RETURN"))
    private void modl$finishAward(CallbackInfoReturnable<Boolean> callback) {
        FeatureHooks.awarding(null);
    }
}
