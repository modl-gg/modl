package gg.modl.minecraft.core.config;

import lombok.Getter;
import org.yaml.snakeyaml.error.YAMLException;

import java.nio.file.Path;

@Getter
public final class UnreadableConfigFile extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private static final String CANNOT_BE_READ = "cannot be read";

    private final String fileName;
    private final String problem;

    private UnreadableConfigFile(String fileName, String problem) {
        super(fileName + ": " + problem, null, false, false);
        this.fileName = fileName;
        this.problem = problem;
    }

    static UnreadableConfigFile notYaml(Path file, YAMLException unreadable) {
        return new UnreadableConfigFile(nameOf(file), YamlProblems.describe(unreadable));
    }

    static UnreadableConfigFile cannotBeRead(Path file) {
        return new UnreadableConfigFile(nameOf(file), CANNOT_BE_READ);
    }

    public static UnreadableConfigFile invalidValue(String fileName, String problem) {
        return new UnreadableConfigFile(fileName, problem);
    }

    private static String nameOf(Path file) {
        return String.valueOf(file.getFileName());
    }
}
