package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.UnmetRequirement;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

public final class SelfUpdateException extends Exception {
    private static final long serialVersionUID = 1L;

    private final PluginUpdateProblem problem;
    private final transient @Nullable UnmetRequirement requirement;

    public SelfUpdateException(PluginUpdateProblem problem, String reason) {
        this(problem, reason, null, null);
    }

    public SelfUpdateException(PluginUpdateProblem problem, String reason, Throwable cause) {
        this(problem, reason, null, cause);
    }

    private SelfUpdateException(PluginUpdateProblem problem, String reason, @Nullable UnmetRequirement requirement,
                                @Nullable Throwable cause) {
        super(reason, cause);
        this.problem = problem;
        this.requirement = requirement;
    }

    public static SelfUpdateException unmet(UnmetRequirement requirement) {
        return new SelfUpdateException(PluginUpdateProblem.REQUIREMENT_UNMET, RequirementText.of(requirement), requirement, null);
    }

    public static SelfUpdateException withoutJar() {
        return new SelfUpdateException(PluginUpdateProblem.JAR_NOT_FOUND, "modl does not know the file it runs from");
    }

    public PluginUpdateProblem problem() {
        return problem;
    }

    public String reason() {
        return String.valueOf(getMessage());
    }

    PluginUpdateReport report(ReleaseVersion version) {
        UnmetRequirement unmet = requirement;
        return unmet == null ? PluginUpdateReport.blocked(version, problem) : PluginUpdateReport.blocked(version, unmet);
    }
}
