package gg.modl.backend.database.sql;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;

@Slf4j
final class MountTable {
    static final Path PROCESS_MOUNT_INFO = Path.of("/proc/self/mountinfo");

    private static final Pattern OCTAL_ESCAPE = Pattern.compile("\\\\([0-7]{3})");
    private static final String FIELD_SEPARATOR = " ";
    private static final String OPTION_SEPARATOR = ",";
    private static final String NO_EXECUTION = "noexec";
    private static final int MOUNT_POINT_FIELD = 4;
    private static final int MOUNT_OPTIONS_FIELD = 5;

    private final List<Mount> mounts;

    private MountTable(List<Mount> mounts) {
        this.mounts = mounts;
    }

    static MountTable ofProcess() {
        if (!Files.isReadable(PROCESS_MOUNT_INFO)) {
            return parse(List.of());
        }
        try {
            return parse(Files.readAllLines(PROCESS_MOUNT_INFO));
        } catch (IOException | UncheckedIOException e) {
            log.debug("Could not read {}", PROCESS_MOUNT_INFO, e);
            return parse(List.of());
        }
    }

    static MountTable parse(List<String> mountInfo) {
        return new MountTable(mountInfo.stream().flatMap(line -> Mount.parse(line).stream()).toList());
    }

    boolean forbidsExecution(Path folder) {
        Path location = realLocation(folder);
        Mount holder = null;
        for (Mount mount : mounts) {
            if (location.startsWith(mount.point())
                && (holder == null || mount.point().getNameCount() >= holder.point().getNameCount())) {
                holder = mount;
            }
        }
        return holder != null && holder.options().contains(NO_EXECUTION);
    }

    private static Path realLocation(Path folder) {
        try {
            return folder.toRealPath();
        } catch (IOException e) {
            return folder.toAbsolutePath().normalize();
        }
    }

    private record Mount(Path point, Set<String> options) {
        static Optional<Mount> parse(String line) {
            String[] fields = line.split(FIELD_SEPARATOR);
            if (fields.length <= MOUNT_OPTIONS_FIELD) {
                return Optional.empty();
            }
            try {
                Path point = Path.of(unescape(fields[MOUNT_POINT_FIELD]));
                if (!point.isAbsolute()) {
                    return Optional.empty();
                }
                return Optional.of(new Mount(point, Set.copyOf(Arrays.asList(fields[MOUNT_OPTIONS_FIELD].split(OPTION_SEPARATOR)))));
            } catch (InvalidPathException e) {
                return Optional.empty();
            }
        }

        private static String unescape(String field) {
            Matcher escape = OCTAL_ESCAPE.matcher(field);
            StringBuilder unescaped = new StringBuilder();
            while (escape.find()) {
                escape.appendReplacement(unescaped, Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(escape.group(1), 8))));
            }
            escape.appendTail(unescaped);
            return unescaped.toString();
        }
    }
}
