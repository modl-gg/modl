package gg.modl.update.host;

import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.LongConsumer;

public final class EmbeddedHostContract {
    public enum Direction {
        IN,
        OUT
    }

    public enum Key {
        PROPERTIES(Direction.IN, "properties", Map.class, true),
        LOG_SINK(Direction.IN, "logSink", BiConsumer.class, true),
        PROGRESS(Direction.IN, "progress", LongConsumer.class, true),
        HOST_VERSION(Direction.IN, "hostVersion", String.class, true),
        HOST_KEY_IDS(Direction.IN, "hostKeyIds", List.class, true),
        UPDATE_PREPARE(Direction.IN, "updatePrepare", Function.class, false),
        UPDATE_RESTART(Direction.IN, "updateRestart", Runnable.class, false),
        PANEL_RESTART(Direction.IN, "panelRestart", Runnable.class, false),
        LOCAL_URL(Direction.OUT, "localUrl", String.class, true),
        PUBLIC_URL(Direction.OUT, "publicUrl", String.class, true),
        VERSION(Direction.OUT, "version", String.class, true),
        MOVING_DATABASE(Direction.OUT, "movingDatabase", String.class, false),
        PLUGIN_URL(Direction.OUT, "pluginUrl", String.class, false);

        private final Direction direction;
        private final String wireName;
        private final Class<?> type;
        private final boolean required;

        Key(Direction direction, String wireName, Class<?> type, boolean required) {
            this.direction = direction;
            this.wireName = wireName;
            this.type = type;
            this.required = required;
        }

        public Direction direction() {
            return direction;
        }

        public String wireName() {
            return wireName;
        }

        public Class<?> type() {
            return type;
        }

        public boolean required() {
            return required;
        }

        public String fixtureLine() {
            return direction.name().toLowerCase(Locale.ROOT) + " " + wireName + " " + type.getName() + " "
                + (required ? "required" : "optional");
        }
    }

    private EmbeddedHostContract() {
    }

    public static final class Inputs {
        private final Map<String, String> properties;
        private final BiConsumer<String, String> logSink;
        private final LongConsumer progress;
        private final ReleaseVersion hostVersion;
        private final List<String> hostKeyIds;
        private final @Nullable Function<String, CompletionStage<Void>> updatePrepare;
        private final @Nullable Runnable updateRestart;
        private final @Nullable Runnable panelRestart;

        private Inputs(Builder builder) {
            this.properties = Collections.unmodifiableMap(new LinkedHashMap<String, String>(builder.properties));
            this.logSink = builder.logSink;
            this.progress = builder.progress;
            this.hostVersion = builder.hostVersion;
            this.hostKeyIds = Collections.unmodifiableList(new ArrayList<String>(builder.hostKeyIds));
            this.updatePrepare = builder.updatePrepare;
            this.updateRestart = builder.updateRestart;
            this.panelRestart = builder.panelRestart;
        }

        public static Builder builder(Map<String, String> properties, BiConsumer<String, String> logSink, LongConsumer progress,
                                      ReleaseVersion hostVersion, List<String> hostKeyIds) {
            return new Builder(properties, logSink, progress, hostVersion, hostKeyIds);
        }

        @SuppressWarnings("unchecked")
        public static Inputs read(Map<String, Object> input) {
            List<String> missing = new ArrayList<String>();
            for (Key key : Key.values()) {
                if (key.direction != Direction.IN) {
                    continue;
                }
                Object value = input.get(key.wireName);
                if (value == null ? key.required : !key.type.isInstance(value)) {
                    missing.add(key.wireName);
                }
            }
            if (!missing.isEmpty()) {
                throw new IllegalArgumentException("The modl plugin passed no valid " + missing + " to the built-in panel");
            }
            ReleaseVersion hostVersion = ReleaseVersion.tryParse(present(input, Key.HOST_VERSION, String.class));
            if (hostVersion == null) {
                throw new IllegalArgumentException("The modl plugin passed an invalid hostVersion to the built-in panel");
            }
            Map<String, String> properties = new LinkedHashMap<String, String>();
            Map<?, ?> given = present(input, Key.PROPERTIES, Map.class);
            for (Map.Entry<?, ?> entry : given.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    properties.put(entry.getKey().toString(), entry.getValue().toString());
                }
            }
            List<String> keyIds = new ArrayList<String>();
            List<?> givenKeyIds = present(input, Key.HOST_KEY_IDS, List.class);
            for (Object keyId : givenKeyIds) {
                keyIds.add(String.valueOf(keyId));
            }
            Builder builder = new Builder(properties, (BiConsumer<String, String>) present(input, Key.LOG_SINK, BiConsumer.class),
                present(input, Key.PROGRESS, LongConsumer.class), hostVersion, keyIds);
            builder.updatePrepare = (Function<String, CompletionStage<Void>>) input.get(Key.UPDATE_PREPARE.wireName);
            builder.updateRestart = (Runnable) input.get(Key.UPDATE_RESTART.wireName);
            builder.panelRestart = (Runnable) input.get(Key.PANEL_RESTART.wireName);
            return builder.build();
        }

        public Inputs withProgress(LongConsumer replacement) {
            Builder builder = new Builder(properties, logSink, replacement, hostVersion, hostKeyIds);
            builder.updatePrepare = updatePrepare;
            builder.updateRestart = updateRestart;
            builder.panelRestart = panelRestart;
            return builder.build();
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            map.put(Key.PROPERTIES.wireName, properties);
            map.put(Key.LOG_SINK.wireName, logSink);
            map.put(Key.PROGRESS.wireName, progress);
            map.put(Key.HOST_VERSION.wireName, hostVersion.toString());
            map.put(Key.HOST_KEY_IDS.wireName, hostKeyIds);
            putIfPresent(map, Key.UPDATE_PREPARE, updatePrepare);
            putIfPresent(map, Key.UPDATE_RESTART, updateRestart);
            putIfPresent(map, Key.PANEL_RESTART, panelRestart);
            return map;
        }

        public Map<String, String> properties() {
            return properties;
        }

        public BiConsumer<String, String> logSink() {
            return logSink;
        }

        public LongConsumer progress() {
            return progress;
        }

        public ReleaseVersion hostVersion() {
            return hostVersion;
        }

        public List<String> hostKeyIds() {
            return hostKeyIds;
        }

        public @Nullable Function<String, CompletionStage<Void>> updatePrepare() {
            return updatePrepare;
        }

        public @Nullable Runnable updateRestart() {
            return updateRestart;
        }

        public @Nullable Runnable panelRestart() {
            return panelRestart;
        }

        public boolean managesUpdates() {
            return updatePrepare != null && updateRestart != null;
        }

        public static final class Builder {
            private final Map<String, String> properties;
            private final BiConsumer<String, String> logSink;
            private final LongConsumer progress;
            private final ReleaseVersion hostVersion;
            private final List<String> hostKeyIds;
            private @Nullable Function<String, CompletionStage<Void>> updatePrepare;
            private @Nullable Runnable updateRestart;
            private @Nullable Runnable panelRestart;

            private Builder(Map<String, String> properties, BiConsumer<String, String> logSink, LongConsumer progress,
                            ReleaseVersion hostVersion, List<String> hostKeyIds) {
                this.properties = properties;
                this.logSink = logSink;
                this.progress = progress;
                this.hostVersion = hostVersion;
                this.hostKeyIds = hostKeyIds;
            }

            public Builder updates(Function<String, CompletionStage<Void>> prepare, Runnable restart) {
                this.updatePrepare = prepare;
                this.updateRestart = restart;
                return this;
            }

            public Builder panelRestart(Runnable restart) {
                this.panelRestart = restart;
                return this;
            }

            public Inputs build() {
                return new Inputs(this);
            }
        }
    }

    public static final class Outputs {
        private static final String TRUE = Boolean.toString(true);

        private final String localUrl;
        private final @Nullable String pluginUrl;
        private final String publicUrl;
        private final String version;
        private final boolean movingDatabase;

        public Outputs(String localUrl, @Nullable String pluginUrl, String publicUrl, String version, boolean movingDatabase) {
            this.localUrl = localUrl;
            this.pluginUrl = pluginUrl;
            this.publicUrl = publicUrl;
            this.version = version;
            this.movingDatabase = movingDatabase;
        }

        public static Outputs read(Map<String, ?> output) {
            List<String> missing = new ArrayList<String>();
            for (Key key : Key.values()) {
                if (key.direction == Direction.OUT && key.required && !(output.get(key.wireName) instanceof String)) {
                    missing.add(key.wireName);
                }
            }
            if (!missing.isEmpty()) {
                throw new IllegalArgumentException("The built-in panel reported no valid " + missing);
            }
            Object pluginUrl = output.get(Key.PLUGIN_URL.wireName);
            return new Outputs(present(output, Key.LOCAL_URL, String.class), pluginUrl instanceof String ? (String) pluginUrl : null,
                present(output, Key.PUBLIC_URL, String.class),
                present(output, Key.VERSION, String.class), TRUE.equals(output.get(Key.MOVING_DATABASE.wireName)));
        }

        public Map<String, String> toMap() {
            Map<String, String> map = new LinkedHashMap<String, String>();
            map.put(Key.LOCAL_URL.wireName, localUrl);
            map.put(Key.PUBLIC_URL.wireName, publicUrl);
            map.put(Key.VERSION.wireName, version);
            map.put(Key.MOVING_DATABASE.wireName, Boolean.toString(movingDatabase));
            if (pluginUrl != null) {
                map.put(Key.PLUGIN_URL.wireName, pluginUrl);
            }
            return map;
        }

        public String localUrl() {
            return localUrl;
        }

        public Optional<String> pluginUrl() {
            return Optional.ofNullable(pluginUrl);
        }

        public String publicUrl() {
            return publicUrl;
        }

        public String version() {
            return version;
        }

        public boolean movingDatabase() {
            return movingDatabase;
        }
    }

    private static <T> T present(Map<String, ?> map, Key key, Class<T> type) {
        Object value = map.get(key.wireName);
        if (!type.isInstance(value)) {
            throw new IllegalArgumentException("The built-in panel contract has no valid " + key.wireName);
        }
        return type.cast(value);
    }

    private static void putIfPresent(Map<String, Object> map, Key key, @Nullable Object value) {
        if (value != null) {
            map.put(key.wireName, value);
        }
    }
}
