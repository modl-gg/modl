package gg.modl.minecraft.core.locale;

public class MessageRenderer {

    public String renderToLegacy(String rawText) {
        return MinimessageRenderer.colorize(rawText);
    }

}
