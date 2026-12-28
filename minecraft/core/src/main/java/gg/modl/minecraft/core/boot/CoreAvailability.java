package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.selfupdate.SelfUpdate;

@FunctionalInterface
public interface CoreAvailability {
    CoreState state();

    default String updateStatus() {
        return SelfUpdate.NONE.describe();
    }
}
