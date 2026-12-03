package gg.modl.backend.storage.backend;

import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageType;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

public final class SwitchableStorageFixtures {
    private SwitchableStorageFixtures() {
    }

    public static SwitchableObjectStorage stable(StorageType kind, ObjectStorage storage) {
        return new SwitchableObjectStorage(new StorageRoute.Stable(kind, storage));
    }

    public static SwitchableObjectStorage movedTo(StorageType kind, ObjectStorage storage, ObjectStorage oldCopy) {
        return new SwitchableObjectStorage(new StorageRoute.Stable(kind, storage, List.of(), List.of(oldCopy)));
    }

    public static SwitchableObjectStorage recognizingFormerBases(SwitchableObjectStorage storage, List<String> formerBases) {
        storage.recognizeFormerUrls(formerBases.stream().<Function<String, Optional<String>>>map(FormerPublicBase::new).toList());
        return storage;
    }
}
