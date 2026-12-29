package gg.modl.update.plugin;

import gg.modl.update.version.CompatibilityHeaders;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

public final class PluginUpdateReport {
    private static final String STATUS = "status";
    private static final String VERSION = "version";
    private static final String PROBLEM = "problem";
    private static final String REQUIREMENT = "requirement";
    private static final String NEEDED = "needed";
    private static final String INSTALLED = "installed";

    private final PluginUpdateStatus status;
    private final ReleaseVersion version;
    private final @Nullable PluginUpdateProblem problem;
    private final @Nullable UnmetRequirement requirement;

    public PluginUpdateReport(PluginUpdateStatus status, ReleaseVersion version, @Nullable PluginUpdateProblem problem,
                              @Nullable UnmetRequirement requirement) {
        this.status = status;
        this.version = version;
        this.problem = problem;
        this.requirement = requirement;
    }

    public static PluginUpdateReport of(PluginUpdateStatus status, ReleaseVersion version) {
        return new PluginUpdateReport(status, version, null, null);
    }

    public static PluginUpdateReport blocked(ReleaseVersion version, PluginUpdateProblem problem) {
        return new PluginUpdateReport(PluginUpdateStatus.BLOCKED, version, problem, null);
    }

    public static PluginUpdateReport blocked(ReleaseVersion version, UnmetRequirement requirement) {
        return new PluginUpdateReport(PluginUpdateStatus.BLOCKED, version, PluginUpdateProblem.REQUIREMENT_UNMET, requirement);
    }

    public static PluginUpdateReport failed(ReleaseVersion version, PluginUpdateProblem problem) {
        return new PluginUpdateReport(PluginUpdateStatus.FAILED, version, problem, null);
    }

    public static @Nullable PluginUpdateReport fromHeader(@Nullable String header) {
        HeaderFields fields = HeaderFields.parse(header, CompatibilityHeaders.MAX_PLUGIN_UPDATE_LENGTH);
        if (fields == null) {
            return null;
        }
        PluginUpdateStatus status = fields.constant(STATUS, PluginUpdateStatus.class, PluginUpdateStatus.OTHER);
        ReleaseVersion version = fields.version(VERSION);
        if (status == null || version == null) {
            return null;
        }
        String requirement = fields.text(REQUIREMENT);
        String needed = fields.text(NEEDED);
        UnmetRequirement unmet = requirement == null || needed == null ? null
            : new UnmetRequirement(requirement, needed, fields.text(INSTALLED));
        return new PluginUpdateReport(status, version, fields.constant(PROBLEM, PluginUpdateProblem.class, PluginUpdateProblem.OTHER), unmet);
    }

    public String toHeader() {
        return new HeaderFields.Builder()
            .with(STATUS, status.name())
            .with(VERSION, version.toString())
            .with(PROBLEM, problem == null ? null : problem.name())
            .with(REQUIREMENT, requirement == null ? null : requirement.name())
            .with(NEEDED, requirement == null ? null : requirement.needed())
            .with(INSTALLED, requirement == null ? null : requirement.installed())
            .build();
    }

    public PluginUpdateStatus status() {
        return status;
    }

    public ReleaseVersion version() {
        return version;
    }

    public @Nullable PluginUpdateProblem problem() {
        return problem;
    }

    public @Nullable UnmetRequirement requirement() {
        return requirement;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (!(other instanceof PluginUpdateReport)) {
            return false;
        }
        PluginUpdateReport that = (PluginUpdateReport) other;
        return status == that.status && version.equals(that.version) && problem == that.problem
            && Objects.equals(requirement, that.requirement);
    }

    @Override
    public int hashCode() {
        return Objects.hash(status, version, problem, requirement);
    }

    @Override
    public String toString() {
        return toHeader();
    }
}
