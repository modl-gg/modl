package gg.modl.minecraft.core.config;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class YamlProblemsTest {
    @Test
    void thePositionCountsLinesAndColumnsFromOne() {
        YAMLException unreadable = assertThrows(YAMLException.class, () -> new Yaml().load("a: 1\nb: @secret"));

        assertEquals("not valid YAML at line 2, column 4", YamlProblems.describePosition(unreadable));
        assertTrue(YamlProblems.describe(unreadable).startsWith("not valid YAML at line 2, column 4 ("),
                YamlProblems.describe(unreadable));
    }

    @Test
    void aFailureWithoutAPositionNamesNone() {
        YAMLException unreadable = new YAMLException("no position");

        assertEquals("not valid YAML", YamlProblems.describePosition(unreadable));
        assertEquals("not valid YAML", YamlProblems.describe(unreadable));
    }
}
