package gg.modl.minecraft.core.command;

public final class CommandLabels {
    private static final char NAMESPACE_SEPARATOR = ':';

    private CommandLabels() {
    }

    public static String withoutNamespace(String label) {
        return label.substring(label.lastIndexOf(NAMESPACE_SEPARATOR) + 1);
    }
}
