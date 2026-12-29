package gg.modl.update.release;

import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

final class ToolArguments {
    private static final String PREFIX = "--";

    private final Map<String, String> values;

    private ToolArguments(Map<String, String> values) {
        this.values = values;
    }

    static ToolArguments parse(String[] args, Set<String> names) throws ReleaseToolException {
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i += 2) {
            String flag = args[i];
            String name = flag.startsWith(PREFIX) ? flag.substring(PREFIX.length()) : "";
            if (!names.contains(name)) {
                throw new ReleaseToolException("Unknown argument " + flag + "; the arguments are " + describe(names));
            }
            if (i + 1 >= args.length) {
                throw new ReleaseToolException(flag + " needs a value");
            }
            if (values.put(name, args[i + 1]) != null) {
                throw new ReleaseToolException(flag + " is given twice");
            }
        }
        return new ToolArguments(values);
    }

    String required(String name) throws ReleaseToolException {
        String value = values.get(name);
        if (value == null || value.isEmpty()) {
            throw new ReleaseToolException(PREFIX + name + " is required");
        }
        return value;
    }

    @Nullable String optional(String name) {
        return values.get(name);
    }

    Path path(String name) throws ReleaseToolException {
        return Path.of(required(name));
    }

    ReleaseVersion version(String name) throws ReleaseToolException {
        return versionOf(name, required(name));
    }

    @Nullable ReleaseVersion optionalVersion(String name) throws ReleaseToolException {
        String value = optional(name);
        return value == null ? null : versionOf(name, value);
    }

    private static ReleaseVersion versionOf(String name, String value) throws ReleaseToolException {
        ReleaseVersion version = ReleaseVersion.tryParse(value);
        if (version == null) {
            throw new ReleaseToolException(PREFIX + name + " " + value + " is not a release version");
        }
        return version;
    }

    private static String describe(Set<String> names) {
        Set<String> sorted = new TreeSet<>();
        for (String name : names) {
            sorted.add(PREFIX + name);
        }
        return String.join(", ", sorted);
    }
}
