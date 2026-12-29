package gg.modl.minecraft.core.connection;

import gg.modl.minecraft.core.connection.config.ForwardingSetting;
import java.util.Objects;

public final class DetectedForwarding {
    private static final DetectedForwarding NONE = new DetectedForwarding(ProxyForwarding.NONE, "");

    private final ProxyForwarding kind;
    private final String source;

    private DetectedForwarding(ProxyForwarding kind, String source) {
        this.kind = kind;
        this.source = source;
    }

    public static DetectedForwarding none() {
        return NONE;
    }

    public static DetectedForwarding by(ForwardingSetting setting) {
        return new DetectedForwarding(setting.kind(), setting.file() + " " + setting.key());
    }

    public static DetectedForwarding byMod(ProxyForwarding kind, String modName) {
        return kind.isEnabled() ? new DetectedForwarding(kind, modName) : NONE;
    }

    public ProxyForwarding kind() {
        return kind;
    }

    public String source() {
        return source;
    }

    public boolean isEnabled() {
        return kind.isEnabled();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof DetectedForwarding)) return false;
        DetectedForwarding that = (DetectedForwarding) other;
        return kind == that.kind && source.equals(that.source);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, source);
    }

    @Override
    public String toString() {
        return isEnabled() ? kind + " (" + source + ")" : kind.toString();
    }
}
