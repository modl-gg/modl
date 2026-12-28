package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.UnmetRequirement;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

final class RequirementText {
    private static final String NEWER_THAN = ">";
    private static final Map<String, String> DISPLAY_NAMES;

    static {
        Map<String, String> names = new HashMap<>();
        names.put("java", "Java");
        names.put("packetevents", "PacketEvents");
        names.put("fabricloader", "Fabric Loader");
        names.put("neoforge", "NeoForge");
        names.put("forge", "Forge");
        DISPLAY_NAMES = Collections.unmodifiableMap(names);
    }

    private RequirementText() {
    }

    static String of(UnmetRequirement requirement) {
        String name = DISPLAY_NAMES.getOrDefault(requirement.name(), requirement.name());
        String needed = requirement.needed();
        String wanted = needed.startsWith(NEWER_THAN)
                ? name + " newer than " + needed.substring(NEWER_THAN.length())
                : name + " " + needed + " or newer";
        String installed = requirement.installed();
        return "it needs " + wanted + ", and this server has " + (installed == null ? "none" : installed);
    }
}
