package gg.modl.minecraft.core.embedded;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class PayloadZips {
    private PayloadZips() {
    }

    static Path zip(Path directory, Path zip) throws IOException {
        Files.createDirectories(zip.getParent());
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(zip))) {
            addEntries(output, directory, "");
        }
        return zip;
    }

    private static void addEntries(ZipOutputStream output, Path directory, String prefix) throws IOException {
        try (DirectoryStream<Path> children = Files.newDirectoryStream(directory)) {
            for (Path child : children) {
                String name = prefix + child.getFileName();
                if (Files.isDirectory(child)) {
                    addEntries(output, child, name + "/");
                } else {
                    output.putNextEntry(new ZipEntry(name));
                    Files.copy(child, output);
                    output.closeEntry();
                }
            }
        }
    }
}
