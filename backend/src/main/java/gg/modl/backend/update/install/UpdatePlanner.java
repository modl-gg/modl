package gg.modl.backend.update.install;

import gg.modl.backend.instance.PanelLocations;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.check.DockerCommands;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.release.UpdateEligibility;
import gg.modl.update.version.ReleaseVersion;
import java.util.function.IntSupplier;

public final class UpdatePlanner {
    private static final String PANEL_INSTRUCTIONS = "Update in " + PanelLocations.UPDATES + ".";

    private final DeploymentProfile profile;
    private final ReleaseBuild build;
    private final IntSupplier javaFeature;

    public UpdatePlanner(DeploymentProfile profile, ReleaseBuild build, IntSupplier javaFeature) {
        this.profile = profile;
        this.build = build;
        this.javaFeature = javaFeature;
    }

    public static UpdatePlanner forThisRuntime(DeploymentProfile profile, ReleaseBuild build) {
        return new UpdatePlanner(profile, build, () -> Runtime.version().feature());
    }

    public ReleaseVersion running() {
        return build.version();
    }

    public UpdateEligibility installability(SignedRelease release) {
        return UpdateEligibility.decide(release, profile.eligibilityHost(), build.version(), javaFeature.getAsInt());
    }

    public boolean requiresPluginUpdate(SignedRelease release) {
        return !release.version().compatibleWith(build.version());
    }

    public boolean installsUpdates() {
        return profile.updateKind().isPresent();
    }

    public UpdateRoute route(SignedRelease release) {
        return route(release, installability(release));
    }

    private UpdateRoute route(SignedRelease release, UpdateEligibility installability) {
        return switch (installability.reason()) {
            case AVAILABLE -> requiresPluginUpdate(release) ? UpdateRoute.WITH_SERVERS : UpdateRoute.PANEL;
            case PLUGIN_JAR_REQUIRED -> requiresPluginUpdate(release) ? UpdateRoute.WITH_SERVERS : UpdateRoute.NOT_HERE;
            case UPGRADE_PATH_UNSUPPORTED, UNMANAGED, DOCKER_PULL, HOST_TOO_OLD, LAUNCHER_TOO_OLD, JAVA_TOO_OLD, ARTIFACT_MISSING,
                 SIGNING_KEY_UNKNOWN_TO_HOST, REQUIREMENT_UNKNOWN -> UpdateRoute.NOT_HERE;
        };
    }

    public String howToUpdate(SignedRelease release) {
        UpdateEligibility installability = installability(release);
        if (route(release, installability) != UpdateRoute.NOT_HERE) {
            return PANEL_INSTRUCTIONS;
        }
        ReleaseVersion target = release.version();
        return switch (installability.reason()) {
            case AVAILABLE -> PANEL_INSTRUCTIONS;
            case DOCKER_PULL -> DockerCommands.howToUpdate(release);
            case UPGRADE_PATH_UNSUPPORTED -> "Install modl " + installability.requiredVersion() + " first, start it once, then this"
                + " version.";
            case UNMANAGED -> profile.replaceInstruction(target);
            case PLUGIN_JAR_REQUIRED -> "modl " + target + " needs the modl " + target + " plugin. " + profile.replaceInstruction(target);
            case HOST_TOO_OLD -> "This modl plugin cannot install modl " + target + "; update the plugin to modl "
                + installability.requiredVersion() + " or newer first.";
            case LAUNCHER_TOO_OLD -> "The running modl jar cannot install modl " + target + " by itself (it needs modl "
                + installability.requiredVersion() + " or newer). " + profile.replaceInstruction(target);
            case JAVA_TOO_OLD -> "modl " + target + " needs Java " + installability.requiredJava() + " or newer; install it, then"
                + " update.";
            case ARTIFACT_MISSING -> "modl " + target + " has no download for this installation. " + profile.replaceInstruction(target);
            case SIGNING_KEY_UNKNOWN_TO_HOST -> "modl " + target + " is signed with a release key this installation does not know yet. "
                + profile.replaceInstruction(target);
            case REQUIREMENT_UNKNOWN -> "modl " + target + " needs a newer installer than this one. " + profile.replaceInstruction(target);
        };
    }
}
