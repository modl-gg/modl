package gg.modl.minecraft.core.connection.config;

import gg.modl.minecraft.core.config.YamlProblems;
import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

final class ConnectionYamlFile {
    private ConnectionYamlFile() {
    }

    static @Nullable Object read(Path file) {
        try (InputStream input = Files.newInputStream(file)) {
            return new Yaml().load(input);
        } catch (IOException unreadable) {
            throw new ConnectionConfigException(file.getFileName() + " could not be read: " + unreadable.getMessage(), unreadable);
        } catch (YAMLException malformed) {
            throw new ConnectionConfigException(file.getFileName() + " is " + YamlProblems.describePosition(malformed));
        } catch (RuntimeException malformed) {
            throw new ConnectionConfigException(file.getFileName() + " is not valid YAML");
        }
    }
}
