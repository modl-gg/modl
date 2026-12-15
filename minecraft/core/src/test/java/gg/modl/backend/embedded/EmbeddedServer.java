package gg.modl.backend.embedded;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.LongConsumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class EmbeddedServer implements Function<Map<String, Object>, AutoCloseable> {
    public static final String CLOSED_PROPERTY = "modl.test.fakeEmbeddedServer.closed";
    public static final String INTERNAL_KEY_PROPERTY = "modl.test.fakeEmbeddedServer.internalKey";
    public static final String STARTING_PROPERTY = "modl.test.fakeEmbeddedServer.starting";
    public static final String HOLD_PROPERTY = "modl.test.fakeEmbeddedServer.hold";
    public static final String FAIL_PROPERTY = "modl.test.fakeEmbeddedServer.fail";
    public static final String FAIL_UPDATE_PROPERTY = "modl.test.fakeEmbeddedServer.failUpdate";
    public static final String NO_OUTPUTS_PROPERTY = "modl.test.fakeEmbeddedServer.noOutputs";
    public static final String INPUT_KEYS_PROPERTY = "modl.test.fakeEmbeddedServer.inputKeys";
    public static final long PROGRESS_BUDGET_SECONDS = 600;
    private static final String PATCH_PREFIX = "patch-";
    private static final int UPDATE_ATTEMPTS = 3;
    private static final long HOLD_LIMIT_MILLIS = 30_000;
    private static final long HOLD_POLL_MILLIS = 10;

    @Override
    @SuppressWarnings("unchecked")
    public AutoCloseable apply(Map<String, Object> input) {
        Map<String, String> properties = (Map<String, String>) input.get("properties");
        System.setProperty(INPUT_KEYS_PROPERTY, String.join(",", new TreeSet<>(input.keySet())));
        ((LongConsumer) input.get("progress")).accept(PROGRESS_BUDGET_SECONDS);
        System.setProperty(STARTING_PROPERTY, "true");
        holdWhileRequested();
        if (Boolean.getBoolean(FAIL_PROPERTY)) throw new IllegalStateException("fake server start failure");
        String version = runningVersion((String) input.get("hostVersion"));
        settleUpdate(Paths.get(properties.get("MODL_DATA_DIR"), "updates"), version);
        System.setProperty(INTERNAL_KEY_PROPERTY, properties.get("MODL_INTERNAL_API_KEY"));
        String localUrl = "http://127.0.0.1:" + properties.get("MODL_PORT");
        String publicUrl = properties.containsKey("MODL_PUBLIC_URL")
                ? properties.get("MODL_PUBLIC_URL")
                : "http://localhost:" + properties.get("MODL_PORT");
        return new Handle(localUrl, publicUrl, version);
    }

    private String runningVersion(String hostVersion) {
        if (!(getClass().getClassLoader() instanceof URLClassLoader loader)) return hostVersion;
        for (URL url : loader.getURLs()) {
            String name = url.getPath().substring(url.getPath().lastIndexOf('/') + 1);
            if (name.startsWith(PATCH_PREFIX) && name.endsWith(".jar")) {
                return name.substring(PATCH_PREFIX.length(), name.length() - ".jar".length());
            }
        }
        return hostVersion;
    }

    private static void settleUpdate(Path updates, String running) {
        Path pendingFile = updates.resolve("pending.json");
        if (!Files.exists(pendingFile)) return;
        try {
            String pending = new String(Files.readAllBytes(pendingFile), StandardCharsets.UTF_8);
            boolean forward = !"ROLLBACK".equals(field(pending, "direction"));
            if (forward && running.equals(field(pending, "to"))) {
                if (Boolean.getBoolean(FAIL_UPDATE_PROPERTY)) throw new IllegalStateException("fake update start failure");
                String committed = "{\"format\":2,\"transactionId\":\"" + field(pending, "id")
                        + "\",\"kind\":\"EMBEDDED\",\"version\":\"" + running
                        + "\",\"artifact\":\"" + field(pending, "toArtifact")
                        + "\",\"committedAt\":\"2026-12-01T12:00:00Z\"}";
                Files.write(updates.resolve("committed.json"), committed.getBytes(StandardCharsets.UTF_8));
                Files.delete(pendingFile);
            } else if (running.equals(field(pending, "from")) && !(forward && stillStaged(pending))) {
                Files.delete(pendingFile);
            }
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static boolean stillStaged(String pending) {
        Matcher attempts = Pattern.compile("\"attempts\"\\s*:\\s*(\\d+)").matcher(pending);
        int made = attempts.find() ? Integer.parseInt(attempts.group(1)) : 0;
        return "STAGED".equals(field(pending, "phase")) && made < UPDATE_ATTEMPTS && !pending.contains("\"timedOutAt\"");
    }

    private static String field(String json, String name) {
        Matcher matcher = Pattern.compile("\"" + name + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static void holdWhileRequested() {
        long deadline = System.currentTimeMillis() + HOLD_LIMIT_MILLIS;
        while (Boolean.getBoolean(HOLD_PROPERTY) && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(HOLD_POLL_MILLIS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static final class Handle implements AutoCloseable, Supplier<Map<String, String>> {
        private final Map<String, String> outputs = new HashMap<>();

        private Handle(String localUrl, String publicUrl, String version) {
            if (Boolean.getBoolean(NO_OUTPUTS_PROPERTY)) return;
            outputs.put("localUrl", localUrl);
            outputs.put("publicUrl", publicUrl);
            outputs.put("version", version);
        }

        @Override
        public Map<String, String> get() {
            return outputs;
        }

        @Override
        public void close() {
            System.setProperty(CLOSED_PROPERTY, "true");
        }
    }
}
