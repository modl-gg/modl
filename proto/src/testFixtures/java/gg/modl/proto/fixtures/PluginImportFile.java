package gg.modl.proto.fixtures;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

public final class PluginImportFile {
    private static final String FILE = "plugin-import-file.json";

    private PluginImportFile() {
    }

    public static String json() {
        try (InputStream input = PluginImportFile.class.getResourceAsStream(FILE)) {
            if (input == null) throw new IllegalStateException("The fixture " + FILE + " is missing");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) bytes.write(buffer, 0, read);
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
