package gg.modl.proto.fixtures;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class NoticeFields {
    private static final String FILE = "notice-fields.txt";
    private static final String STAFF_NOTICE = "staff-notice", PLAYER_NOTIFICATION = "player-notification",
            ISSUED_ACTION = "issued-action";

    private NoticeFields() {
    }

    public static Map<String, List<String>> staffNotices() {
        return byName(STAFF_NOTICE);
    }

    public static List<String> staffNotice(String type) {
        return named(staffNotices(), type);
    }

    public static Map<String, List<String>> playerNotifications() {
        return byName(PLAYER_NOTIFICATION);
    }

    public static List<String> playerNotification(String type) {
        return named(playerNotifications(), type);
    }

    public static List<String> issuedActions() {
        List<List<String>> lines = lines(ISSUED_ACTION);
        if (lines.size() != 1) throw new IllegalStateException(FILE + " needs exactly one " + ISSUED_ACTION + " line");
        return lines.get(0);
    }

    private static List<String> named(Map<String, List<String>> entries, String name) {
        List<String> fields = entries.get(name);
        if (fields == null) throw new IllegalArgumentException(FILE + " has no line for " + name);
        return fields;
    }

    private static Map<String, List<String>> byName(String kind) {
        Map<String, List<String>> entries = new LinkedHashMap<>();
        for (List<String> line : lines(kind)) {
            if (line.isEmpty()) throw new IllegalStateException("A " + kind + " line in " + FILE + " has no name");
            if (entries.put(line.get(0), line.subList(1, line.size())) != null) {
                throw new IllegalStateException(FILE + " lists " + line.get(0) + " twice");
            }
        }
        return Collections.unmodifiableMap(entries);
    }

    private static List<List<String>> lines(String kind) {
        List<List<String>> matching = new ArrayList<>();
        try (InputStream input = NoticeFields.class.getResourceAsStream(FILE)) {
            if (input == null) throw new IllegalStateException("The fixture " + FILE + " is missing");
            BufferedReader lines = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                if (line.isEmpty()) continue;
                List<String> words = Arrays.asList(line.split(" "));
                if (words.get(0).equals(kind)) matching.add(Collections.unmodifiableList(new ArrayList<>(words.subList(1, words.size()))));
            }
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        return matching;
    }
}
