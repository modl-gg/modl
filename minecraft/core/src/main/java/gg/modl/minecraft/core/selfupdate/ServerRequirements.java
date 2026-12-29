package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.plugin.PluginRequirements;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.UnmetRequirement;
import gg.modl.update.release.SignedRelease;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

final class ServerRequirements {
    private ServerRequirements() {
    }

    static void requireMetBy(UpdateSite site, SignedRelease release, Path jar) throws SelfUpdateException {
        if (!release.manifest().unknownRequirements().isEmpty()) throw unknown();
        Optional<PluginRequirements> requirements;
        try {
            requirements = ModlJar.requirementsOf(jar);
        } catch (IOException unreadable) {
            throw new SelfUpdateException(PluginUpdateProblem.RELEASE_REJECTED, jar + " is not readable", unreadable);
        }
        if (!requirements.isPresent()) throw unknown();
        PluginRequirements.Check check = requirements.get().check(site.requirementsServer(), site.installedVersions());
        switch (check.verdict()) {
            case MET:
                return;
            case UNSUPPORTED:
                throw new SelfUpdateException(PluginUpdateProblem.SERVER_UNSUPPORTED, "it does not run on " + described(site.requirementsServer()));
            case UNMET:
                Optional<UnmetRequirement> unmet = check.requirement();
                throw unmet.isPresent() ? SelfUpdateException.unmet(unmet.get()) : unknown();
            case UNKNOWN:
                throw unknown();
        }
        throw new IllegalStateException("Unhandled verdict " + check.verdict());
    }

    private static String described(String server) {
        return server.replace("/", " for Minecraft ");
    }

    private static SelfUpdateException unknown() {
        return new SelfUpdateException(PluginUpdateProblem.REQUIREMENT_UNKNOWN, "it has a requirement this version does not know, so"
                + " replace the modl file by hand");
    }
}
