package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import gg.modl.minecraft.modded.adapter.features.FeatureHooks;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(PlayerAdvancements.class)
public abstract class AdvancementMixin {
    @Shadow
    private ServerPlayer player;

    @WrapMethod(method = "award")
    private boolean modl$award(AdvancementHolder advancement, String criterion, Operation<Boolean> original) {
        return FeatureHooks.whileAwarding(player, () -> original.call(advancement, criterion));
    }
}
