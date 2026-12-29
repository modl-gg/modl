package gg.modl.minecraft.modded.adapter.compat;

import java.util.List;

public final class ClickEvents {
    private ClickEvents() {
    }

    public static List<Boolean> positionsOfOneClick() {
        return List.of(true, false);
    }
}
