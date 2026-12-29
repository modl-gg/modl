package gg.modl.update.plugin;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

final class RequirementNames {
    private static final Map<String, String> DISPLAYED;

    static {
        Map<String, String> names = new HashMap<String, String>();
        names.put(PluginRequirements.JAVA, "Java");
        names.put(PluginRequirements.PACKET_EVENTS, "PacketEvents");
        names.put("fabricloader", "Fabric Loader");
        names.put("neoforge", "NeoForge");
        names.put("forge", "Forge");
        DISPLAYED = Collections.unmodifiableMap(names);
    }

    private RequirementNames() {
    }

    static String displayed(String name) {
        String displayed = DISPLAYED.get(name);
        return displayed == null ? name : displayed;
    }
}
