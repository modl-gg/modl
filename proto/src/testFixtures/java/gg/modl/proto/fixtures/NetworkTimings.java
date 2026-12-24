package gg.modl.proto.fixtures;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

public final class NetworkTimings {
    private static final String FILE = "network-timings.txt";
    private static final String SEPARATOR = "\t";
    private static final String MODERATION_SOURCE_RETIREMENT = "moderation-source-retirement-seconds";

    private NetworkTimings() {
    }

    public static Duration moderationSourceRetirement() {
        return Duration.ofSeconds(valueOf(MODERATION_SOURCE_RETIREMENT));
    }

    private static long valueOf(String name) {
        try (InputStream input = NetworkTimings.class.getResourceAsStream(FILE)) {
            if (input == null) throw new IllegalStateException("The fixture " + FILE + " is missing");
            BufferedReader lines = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                String[] parts = line.split(SEPARATOR, 2);
                if (parts.length == 2 && parts[0].equals(name)) return Long.parseLong(parts[1]);
            }
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        throw new IllegalStateException(FILE + " has no " + name);
    }
}
