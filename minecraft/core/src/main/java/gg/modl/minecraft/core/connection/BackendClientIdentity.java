package gg.modl.minecraft.core.connection;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.update.plugin.PluginServerRole;
import gg.modl.update.version.CompatibilityHeaders;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BackendClientIdentity {
    String pluginVersion;
    String bootId;
    PlatformType platform;
    PluginServerRole role;

    public static BackendClientIdentity newBoot(PlatformType platform, PluginServerRole role) {
        return new BackendClientIdentity(PluginInfo.VERSION, UUID.randomUUID().toString(), platform, role);
    }

    Map<String, String> compatibilityHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(CompatibilityHeaders.PLUGIN_VERSION, pluginVersion);
        headers.put(CompatibilityHeaders.BOOT_ID, bootId);
        headers.put(CompatibilityHeaders.PLATFORM, platform.name());
        headers.put(CompatibilityHeaders.SERVER_ROLE, role.name());
        return headers;
    }
}
