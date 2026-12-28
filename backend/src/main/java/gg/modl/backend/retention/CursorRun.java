package gg.modl.backend.retention;

import java.util.Optional;

record CursorRun<K>(long deleted, Optional<K> stoppedAt) {
}
