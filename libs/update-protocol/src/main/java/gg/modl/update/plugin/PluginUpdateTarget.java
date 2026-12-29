package gg.modl.update.plugin;

import gg.modl.update.version.CompatibilityHeaders;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

public final class PluginUpdateTarget {
    private static final String VERSION = "version";
    private static final String INSTALL = "install";
    private static final String ATTEMPT = "attempt";

    private final ReleaseVersion version;
    private final boolean install;
    private final long attempt;

    public PluginUpdateTarget(ReleaseVersion version, boolean install, long attempt) {
        if (attempt < 0) {
            throw new IllegalArgumentException("A plugin update attempt is never negative: " + attempt);
        }
        this.version = version;
        this.install = install;
        this.attempt = attempt;
    }

    public static @Nullable PluginUpdateTarget fromHeaders(@Nullable String target, @Nullable String serverVersion) {
        PluginUpdateTarget named = parse(target);
        if (named != null) {
            return named;
        }
        ReleaseVersion server = ReleaseVersion.tryParse(serverVersion);
        return server == null ? null : new PluginUpdateTarget(server, true, 0);
    }

    static @Nullable PluginUpdateTarget parse(@Nullable String header) {
        HeaderFields fields = HeaderFields.parse(header, CompatibilityHeaders.MAX_PLUGIN_TARGET_LENGTH);
        ReleaseVersion version = fields == null ? null : fields.version(VERSION);
        if (fields == null || version == null) {
            return null;
        }
        Long attempt = attempt(fields.text(ATTEMPT));
        return attempt == null ? null : new PluginUpdateTarget(version, Boolean.parseBoolean(fields.text(INSTALL)), attempt);
    }

    private static @Nullable Long attempt(@Nullable String text) {
        if (text == null) {
            return 0L;
        }
        try {
            long attempt = Long.parseLong(text);
            return attempt < 0 ? null : attempt;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    public String toHeader() {
        return new HeaderFields.Builder()
            .with(VERSION, version.toString())
            .with(INSTALL, Boolean.toString(install))
            .with(ATTEMPT, Long.toString(attempt))
            .build();
    }

    public ReleaseVersion version() {
        return version;
    }

    public boolean install() {
        return install;
    }

    public long attempt() {
        return attempt;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (!(other instanceof PluginUpdateTarget)) {
            return false;
        }
        PluginUpdateTarget that = (PluginUpdateTarget) other;
        return version.equals(that.version) && install == that.install && attempt == that.attempt;
    }

    @Override
    public int hashCode() {
        return Objects.hash(version, install, attempt);
    }

    @Override
    public String toString() {
        return toHeader();
    }
}
