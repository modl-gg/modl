package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.plugin.UnmetRequirement;

final class RequirementText {
    private static final String NEWER_THAN = ">";

    private RequirementText() {
    }

    static String of(UnmetRequirement requirement) {
        String name = requirement.displayName();
        String needed = requirement.needed();
        String wanted = needed.startsWith(NEWER_THAN)
                ? name + " newer than " + needed.substring(NEWER_THAN.length())
                : name + " " + needed + " or newer";
        String installed = requirement.installed();
        return "it needs " + wanted + ", and this server has " + (installed == null ? "none" : installed);
    }
}
