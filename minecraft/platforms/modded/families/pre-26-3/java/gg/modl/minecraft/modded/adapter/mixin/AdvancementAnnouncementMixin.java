package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import gg.modl.minecraft.modded.adapter.features.FeatureHooks;
import net.minecraft.advancements.DisplayInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DisplayInfo.class)
public abstract class AdvancementAnnouncementMixin {
    @ModifyReturnValue(method = "shouldAnnounceChat", at = @At("RETURN"))
    private boolean modl$announceToChat(boolean announces) {
        return announces && FeatureHooks.announcesAdvancement();
    }
}
