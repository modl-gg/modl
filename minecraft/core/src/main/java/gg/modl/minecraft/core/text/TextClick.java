package gg.modl.minecraft.core.text;

import java.util.Objects;

public final class TextClick {
    public enum Action {
        OPEN_URL,
        RUN_COMMAND,
        SUGGEST_COMMAND,
        COPY_TO_CLIPBOARD
    }

    private final Action action;
    private final String value;

    private TextClick(Action action, String value) {
        this.action = action;
        this.value = value;
    }

    public static TextClick openUrl(String url) {
        return new TextClick(Action.OPEN_URL, url);
    }

    public static TextClick runCommand(String command) {
        return new TextClick(Action.RUN_COMMAND, command);
    }

    public static TextClick suggestCommand(String command) {
        return new TextClick(Action.SUGGEST_COMMAND, command);
    }

    public static TextClick copyToClipboard(String text) {
        return new TextClick(Action.COPY_TO_CLIPBOARD, text);
    }

    public Action action() {
        return action;
    }

    public String value() {
        return value;
    }

    TextClick withValue(String replacement) {
        return new TextClick(action, replacement);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof TextClick)) return false;
        TextClick that = (TextClick) other;
        return action == that.action && value.equals(that.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(action, value);
    }

    @Override
    public String toString() {
        return action + "(" + value + ")";
    }
}
