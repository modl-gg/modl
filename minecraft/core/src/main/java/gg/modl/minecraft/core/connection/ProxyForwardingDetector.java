package gg.modl.minecraft.core.connection;

import gg.modl.minecraft.core.connection.config.ForwardingSetting;
import gg.modl.minecraft.core.util.YamlValues;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class ProxyForwardingDetector {
    private final Path serverRoot;

    public ProxyForwardingDetector(Path serverRoot) {
        this.serverRoot = serverRoot;
    }

    public DetectedForwarding detect() {
        for (ForwardingSetting setting : ForwardingSetting.IN_PRECEDENCE) {
            if (enabled(setting)) return DetectedForwarding.by(setting);
        }
        return DetectedForwarding.none();
    }

    private boolean enabled(ForwardingSetting setting) {
        Path file = serverRoot.resolve(setting.file());
        if (!Files.isRegularFile(file)) return false;
        try (InputStream input = Files.newInputStream(file)) {
            Object root = new Yaml().load(input);
            return root instanceof Map && YamlValues.coerceBoolean(YamlValues.nested((Map<?, ?>) root, setting.key()), false);
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
    }
}
