package gg.modl.backend.backup;

import java.io.IOException;
import java.nio.file.Path;

@FunctionalInterface
interface ArchiveDeletion {
    void delete(Path archive) throws IOException;
}
