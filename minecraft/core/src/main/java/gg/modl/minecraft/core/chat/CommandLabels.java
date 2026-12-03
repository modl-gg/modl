package gg.modl.minecraft.core.chat;

final class CommandLabels {
    private static final char NAMESPACE_SEPARATOR = ':';

    private CommandLabels() {
    }

    static String withoutNamespace(String label) {
        return label.substring(label.lastIndexOf(NAMESPACE_SEPARATOR) + 1);
    }
}
