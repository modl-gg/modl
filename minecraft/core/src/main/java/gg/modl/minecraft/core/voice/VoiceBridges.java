package gg.modl.minecraft.core.voice;

import gg.modl.update.host.JvmRegistry;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class VoiceBridges {
    private static final String OBJECT_NAME_PREFIX = "gg.modl:type=VoiceBridge,name=";
    private static final String HOLDER_KEY = "holder";

    private VoiceBridges() {
    }

    public static Map<String, Object> holder(String bridgeName) {
        JvmRegistry registry = new JvmRegistry(OBJECT_NAME_PREFIX + bridgeName,
                "Connects the voice chat plugin to the running modl across reloads");
        return registry.shared(HOLDER_KEY, new ConcurrentHashMap<String, Object>());
    }
}
