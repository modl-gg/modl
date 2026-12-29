package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.PluginJarLayout;
import gg.modl.update.plugin.PluginRequirements;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class ModlJar {
    private static final int BUFFER_BYTES = 4096;

    private ModlJar() {
    }

    static boolean is(Path file) {
        if (!Files.isRegularFile(file)) return false;
        try (ZipFile jar = new ZipFile(file.toFile())) {
            return jar.getEntry(PluginJarLayout.EMBEDDED_PAYLOAD_PIN) != null;
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
    }

    static Optional<PluginRequirements> requirementsOf(Path file) throws IOException {
        try (ZipFile jar = new ZipFile(file.toFile())) {
            ZipEntry entry = jar.getEntry(PluginRequirements.ENTRY);
            if (entry == null) return Optional.empty();
            try (InputStream input = jar.getInputStream(entry)) {
                return Optional.of(PluginRequirements.parse(readBounded(input)));
            }
        }
    }

    private static String readBounded(InputStream input) throws IOException {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        byte[] buffer = new byte[BUFFER_BYTES];
        int read;
        while ((read = input.read(buffer)) >= 0) {
            content.write(buffer, 0, read);
            if (content.size() > PluginRequirements.MAX_BYTES) throw new IOException(PluginRequirements.ENTRY + " is too large");
        }
        return new String(content.toByteArray(), StandardCharsets.UTF_8);
    }
}
