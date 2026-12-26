package gg.modl.minecraft.core.config;

import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;

public final class YamlProblems {
    private static final String NOT_YAML = "not valid YAML";

    private YamlProblems() {
    }

    public static String describe(YAMLException unreadable) {
        if (!(unreadable instanceof MarkedYAMLException)) return NOT_YAML;
        return describePosition(unreadable) + problem(((MarkedYAMLException) unreadable).getProblem());
    }

    public static String describePosition(YAMLException unreadable) {
        if (!(unreadable instanceof MarkedYAMLException)) return NOT_YAML;
        return NOT_YAML + location(((MarkedYAMLException) unreadable).getProblemMark());
    }

    private static String location(@Nullable Mark mark) {
        if (mark == null) return "";
        return " at line " + (mark.getLine() + 1) + ", column " + (mark.getColumn() + 1);
    }

    private static String problem(@Nullable String problem) {
        if (problem == null || problem.trim().isEmpty()) return "";
        return " (" + problem.trim().replaceAll("\\s+", " ") + ")";
    }
}
