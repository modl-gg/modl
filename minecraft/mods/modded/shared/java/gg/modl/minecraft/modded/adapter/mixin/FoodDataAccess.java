package gg.modl.minecraft.modded.adapter.mixin;

import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(FoodData.class)
public interface FoodDataAccess {
    @Accessor("exhaustionLevel")
    float modl$exhaustion();

    @Accessor("exhaustionLevel")
    void modl$setExhaustion(float exhaustion);
}
