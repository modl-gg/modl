package gg.modl.proto.fixtures;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class PermissionIds {
    private static final String FILE = "permission-ids.txt";

    private PermissionIds() {
    }

    public static List<String> catalog() {
        List<String> ids = new ArrayList<>();
        try (InputStream input = PermissionIds.class.getResourceAsStream(FILE)) {
            if (input == null) throw new IllegalStateException("The fixture " + FILE + " is missing");
            BufferedReader lines = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                if (!line.isEmpty()) ids.add(line);
            }
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        return Collections.unmodifiableList(ids);
    }
}
