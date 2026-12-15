package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.util.JavaRuntime;
import gg.modl.update.ReleaseTrust;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;
import gg.modl.update.UpdateEligibility;
import gg.modl.update.UpdateEligibility.Host;
import gg.modl.update.UpdateStateException;

final class EmbeddedEligibility {
    private EmbeddedEligibility() {
    }

    static UpdateEligibility decide(SignedRelease release, ReleaseVersion host, ReleaseVersion running, ReleaseTrust trust)
            throws UpdateStateException {
        return UpdateEligibility.decide(release, Host.embeddedPlugin(host, trust.keys().keyIds()), running,
                JavaRuntime.currentFeatureVersion());
    }

    static String refusal(UpdateEligibility eligibility, ReleaseVersion release, ReleaseVersion host) {
        String replaceJar = " Replace the modl plugin jar with modl " + release + ".";
        switch (eligibility.reason()) {
            case PLUGIN_JAR_REQUIRED:
                return "modl " + release + " is not a patch release of modl " + host.compatibleVersions() + "." + replaceJar;
            case HOST_TOO_OLD:
                return "modl " + release + " needs the modl plugin " + eligibility.requiredVersion() + " or newer." + replaceJar;
            case JAVA_TOO_OLD:
                return "modl " + release + " needs Java " + eligibility.requiredJava() + " or newer. Update Java first.";
            case ARTIFACT_MISSING:
                return "The modl " + release + " release has no built-in panel archive." + replaceJar;
            case UPGRADE_PATH_UNSUPPORTED:
                return "modl " + release + " needs modl " + eligibility.requiredVersion() + " first. Update to that version, start"
                        + " it once, then update again.";
            case SIGNING_KEY_UNKNOWN_TO_HOST:
                return "modl " + release + " is signed with a key this modl plugin does not know." + replaceJar;
            case REQUIREMENT_UNKNOWN:
                return "modl " + release + " has requirements this modl plugin does not know." + replaceJar;
            case AVAILABLE:
            case UNMANAGED:
            case DOCKER_PULL:
            case LAUNCHER_TOO_OLD:
                return "modl " + release + " cannot be installed by this modl plugin (" + eligibility.reason() + ")." + replaceJar;
            default:
                throw new IllegalArgumentException("Unknown update eligibility " + eligibility.reason());
        }
    }
}
