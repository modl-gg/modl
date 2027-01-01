package gg.modl.backend.update.deployment;

import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.version.ReleaseVersion;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

public final class LauncherProtocol {
    public static final int FORMAT = 1;
    public static final String RAN_OUT_OF_MEMORY = "modl.ran-out-of-memory";
    public static final String ENVIRONMENT = "MODL_LAUNCHER";
    public static final int RESTART_FOR_UPDATE_EXIT_CODE = 75;
    public static final int RESTART_EXIT_CODE = 76;
    public static final String STOP_SIGNAL = "stdin-eof";
    static final String PAIR_SEPARATOR = ";";
    static final String LIST_SEPARATOR = ",";
    static final String VERSION_KEY = "version";
    static final String KEYS_KEY = "keys";
    static final String CAPABILITIES_KEY = "capabilities";
    static final String DATA_DIRECTORY_KEY = "dataDir";
    static final String DATA_DIRECTORY_PROPERTY = "modl.data-dir";

    public enum Capability {
        RESTART("restart"),
        UPDATE("update");

        private final String wireName;

        Capability(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }

        static Optional<Capability> named(String wireName) {
            return Arrays.stream(values()).filter(capability -> capability.wireName.equals(wireName)).findFirst();
        }
    }

    private LauncherProtocol() {
    }

    public static Descriptor parse(String text) {
        Map<String, String> pairs = new LinkedHashMap<>();
        for (String pair : text.split(PAIR_SEPARATOR, -1)) {
            int equals = pair.indexOf('=');
            if (equals > 0) {
                pairs.putIfAbsent(pair.substring(0, equals).trim(), decode(pair.substring(equals + 1)));
            }
        }
        String versionText = pairs.get(VERSION_KEY);
        if (versionText == null || versionText.isBlank()) {
            throw new LauncherProtocolException(ENVIRONMENT + " names no launcher version");
        }
        ReleaseVersion version = ReleaseVersion.tryParse(versionText.trim());
        if (version == null) {
            throw new LauncherProtocolException(ENVIRONMENT + " names an invalid launcher version: " + versionText.trim());
        }
        return new Descriptor(version, keyIds(pairs.get(KEYS_KEY)), capabilities(pairs.get(CAPABILITIES_KEY)),
            dataDirectory(pairs.get(DATA_DIRECTORY_KEY)));
    }

    public static List<String> fixtureLines() {
        List<String> lines = new ArrayList<>();
        lines.add("modl-launcher-protocol " + FORMAT);
        lines.add("environment " + ENVIRONMENT);
        lines.add("pair-separator " + PAIR_SEPARATOR);
        lines.add("list-separator " + LIST_SEPARATOR);
        lines.add("value-encoding url-utf-8");
        lines.add("key " + VERSION_KEY + " required");
        lines.add("key " + KEYS_KEY + " optional");
        lines.add("key " + CAPABILITIES_KEY + " optional");
        lines.add("key " + DATA_DIRECTORY_KEY + " optional");
        lines.add("unknown-keys ignored");
        Arrays.stream(Capability.values()).forEach(capability -> lines.add("capability " + capability.wireName()));
        lines.add("unknown-capabilities ignored");
        lines.add("exit restart-for-update " + RESTART_FOR_UPDATE_EXIT_CODE);
        lines.add("exit restart " + RESTART_EXIT_CODE);
        lines.add("stop " + STOP_SIGNAL);
        return List.copyOf(lines);
    }

    private static Set<String> keyIds(@Nullable String text) {
        Set<String> keyIds = new TreeSet<>();
        for (String keyId : list(text)) {
            String normalized = keyId.toLowerCase(Locale.ROOT);
            if (normalized.length() != ReleaseKeys.KEY_ID_LENGTH || !normalized.chars().allMatch(LauncherProtocol::isHex)) {
                throw new LauncherProtocolException(ENVIRONMENT + " names an invalid release key id: " + keyId);
            }
            keyIds.add(normalized);
        }
        return Set.copyOf(keyIds);
    }

    private static boolean isHex(int character) {
        return (character >= '0' && character <= '9') || (character >= 'a' && character <= 'f');
    }

    private static Set<Capability> capabilities(@Nullable String text) {
        Set<Capability> capabilities = EnumSet.noneOf(Capability.class);
        list(text).forEach(name -> Capability.named(name).ifPresent(capabilities::add));
        return Set.copyOf(capabilities);
    }

    private static @Nullable Path dataDirectory(@Nullable String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Path directory = Path.of(text);
        if (!directory.isAbsolute()) {
            throw new LauncherProtocolException(ENVIRONMENT + " names a data directory that is not absolute: " + text);
        }
        return directory.normalize();
    }

    private static List<String> list(@Nullable String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return Arrays.stream(text.split(LIST_SEPARATOR)).map(String::trim).filter(value -> !value.isEmpty()).toList();
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new LauncherProtocolException(ENVIRONMENT + " holds a value that is not URL encoded: " + value);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    public record Descriptor(ReleaseVersion version, Set<String> keyIds, Set<Capability> capabilities,
                             @Nullable Path dataDirectory) {
        public Descriptor {
            keyIds = Set.copyOf(keyIds);
            capabilities = capabilities.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(capabilities));
        }

        public static Descriptor ofThisLauncher(ReleaseVersion version, Set<String> keyIds, Path dataDirectory) {
            return new Descriptor(version, keyIds, EnumSet.allOf(Capability.class), dataDirectory.toAbsolutePath().normalize());
        }

        public Map<String, Object> childProperties(Map<String, Object> dotenv) {
            Map<String, Object> properties = new LinkedHashMap<>(dotenv);
            if (dataDirectory != null) {
                properties.put(DATA_DIRECTORY_PROPERTY, dataDirectory.toString());
            }
            return Map.copyOf(properties);
        }

        public boolean can(Capability capability) {
            return capabilities.contains(capability);
        }

        public String format() {
            List<String> pairs = new ArrayList<>();
            pairs.add(VERSION_KEY + "=" + encode(version.toString()));
            pairs.add(KEYS_KEY + "=" + encode(String.join(LIST_SEPARATOR, new TreeSet<>(keyIds))));
            pairs.add(CAPABILITIES_KEY + "=" + encode(Arrays.stream(Capability.values()).filter(this::can)
                .map(Capability::wireName).collect(Collectors.joining(LIST_SEPARATOR))));
            if (dataDirectory != null) {
                pairs.add(DATA_DIRECTORY_KEY + "=" + encode(dataDirectory.toString()));
            }
            return String.join(PAIR_SEPARATOR, pairs);
        }
    }
}
