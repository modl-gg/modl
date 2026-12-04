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

    public static SwitchableObjectStorage readingAlsoFrom(StorageType kind, ObjectStorage storage, ObjectStorage fallback) {
        return new SwitchableObjectStorage(new StorageRoute.Stable(kind, storage, List.of(fallback), List.of()));
    }

    public static SwitchableObjectStorage moving(StorageType sourceKind, ObjectStorage source, StorageType targetKind,
                                                 ObjectStorage target) {
        return new SwitchableObjectStorage(new StorageRoute.Migrating(sourceKind, source, targetKind, target));
    }

    public static SwitchableObjectStorage recognizingFormerBases(SwitchableObjectStorage storage, List<String> formerBases) {
        storage.recognizeFormerUrls(formerBases.stream().<Function<String, Optional<String>>>map(FormerPublicBase::new).toList());
        return storage;
    }
}
