package gg.modl.minecraft.core.config;

import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

public final class YamlFiles {
    private YamlFiles() {
    }

    public static @Nullable Object read(Path file) {
        if (!Files.exists(file)) return null;
        try (InputStream stream = Files.newInputStream(file)) {
            return new Yaml().load(stream);
        } catch (YAMLException notYaml) {
            if (notYaml.getCause() instanceof IOException) throw UnreadableConfigFile.cannotBeRead(file);
            throw UnreadableConfigFile.notYaml(file, notYaml);
        } catch (IOException unreadable) {
            throw UnreadableConfigFile.cannotBeRead(file);
        }
    }
}
