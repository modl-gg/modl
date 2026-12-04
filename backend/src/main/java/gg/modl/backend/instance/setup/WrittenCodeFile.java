package gg.modl.backend.instance.setup;

import gg.modl.backend.infrastructure.util.DigestUtils;
import java.nio.file.Path;

record WrittenCodeFile(Path path, String contentSha256) {
    static WrittenCodeFile of(Path path, String content) {
        return new WrittenCodeFile(path, DigestUtils.sha256Hex(content));
    }

    boolean isAt(Path other) {
        return path.equals(other);
    }

    boolean holds(String content) {
        return contentSha256.equals(DigestUtils.sha256Hex(content));
    }
}
