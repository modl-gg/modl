package gg.modl.minecraft.core.locale;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MinimessageRendererTest {
    @Test
    void convertsLegacyAmpersandColorsAndFormatsToMiniMessage() {
        assertEquals(
                "<green>Green <red>Red <b>bold <r>reset",
                MinimessageRenderer.colorize("&aGreen &cRed &lbold &rreset"));
    }
}
