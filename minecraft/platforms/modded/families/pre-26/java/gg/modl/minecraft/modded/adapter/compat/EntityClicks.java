package gg.modl.minecraft.modded.adapter.compat;

public final class EntityClicks {
    private EntityClicks() {
    }

    public static boolean selects(boolean atPosition) {
        return !atPosition;
    }
}
