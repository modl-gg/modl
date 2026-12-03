package gg.modl.backend.storage;

import java.nio.file.Path;

public sealed interface ServedObject {
    record LocalFile(Path path, StoredObject metadata) implements ServedObject {
    }

    record Redirect(String url) implements ServedObject {
    }

    record Missing() implements ServedObject {
    }
}
