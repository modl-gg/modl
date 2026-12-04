package gg.modl.minecraft.features;

import java.util.function.Consumer;

public interface FeaturesReloader {
    void reload(Consumer<FeaturesReloadResult> done);
}
