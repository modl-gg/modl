package gg.modl.backend.storage.backend;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import gg.modl.backend.storage.ListedObject;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.ServedObject;
import gg.modl.backend.storage.StorageLocation;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.StorageFolders;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.StoredObjectRoute;
import gg.modl.backend.storage.UploadTarget;
import java.io.InputStream;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class SwitchableObjectStorage implements ObjectStorage, StorageLocation {
    private static final long LOCATED_KEYS = 10_000;

    private final AtomicReference<StorageRoute> route;
    private final AtomicReference<List<Function<String, Optional<String>>>> formerUrlParsers =
        new AtomicReference<>(List.of());
    private final Cache<String, ObjectStorage> locatedHolders = Caffeine.newBuilder().maximumSize(LOCATED_KEYS).build();

    SwitchableObjectStorage(StorageRoute initial) {
        this.route = new AtomicReference<>(initial);
    }

    StorageRoute route() {
        return route.get();
    }

    void use(StorageRoute next) {
        route.set(next);
        locatedHolders.invalidateAll();
    }

    void recognizeFormerUrls(List<Function<String, Optional<String>>> parsers) {
        formerUrlParsers.set(List.copyOf(parsers));
    }

    @Override
    public boolean writesToLocalDisk() {
        return route.get().writeKind() == StorageType.LOCAL;
    }

    @Override
    public UploadTarget presignUpload(String key, String contentType, long contentLength) {
        return route.get().writeTarget().presignUpload(key, contentType, contentLength);
    }

    @Override
    public String publicUrl(String key) {
        if (!StorageFolders.servedByStorageUrl(key)) {
            throw new IllegalArgumentException("The key " + key + " has no public storage URL");
        }
        return StoredObjectRoute.of(key);
    }

    @Override
    public Optional<String> keyFromPublicUrl(String url) {
        Optional<String> routed = StoredObjectRoute.keyOf(url);
        if (routed.isPresent()) {
            return routed;
        }
        for (ObjectStorage storage : route.get().readOrder()) {
            Optional<String> key = storage.keyFromPublicUrl(url);
            if (key.isPresent()) {
                return key;
            }
        }
        return formerUrlParsers.get().stream().map(parser -> parser.apply(url)).flatMap(Optional::stream).findFirst();
    }

    @Override
    public String publicBaseUrl() {
        return route.get().writeTarget().publicBaseUrl();
    }

    @Override
    public boolean exists(String key) {
        return route.get().readOrder().stream().anyMatch(storage -> storage.exists(key));
    }

    @Override
    public Optional<StoredObject> stat(String key) {
        for (ObjectStorage storage : route.get().readOrder()) {
            Optional<StoredObject> stored = storage.stat(key);
            if (stored.isPresent()) {
                return stored;
            }
        }
        return Optional.empty();
    }

    @Override
    public InputStream read(String key) {
        return holderOf(key).read(key);
    }

    @Override
    public void write(String key, InputStream data, long contentLength, String contentType) {
        route.get().writeTarget().write(key, data, contentLength, contentType);
    }

    @Override
    public Set<String> deleteAll(Collection<String> keys) {
        StorageRoute current = route.get();
        List<ObjectStorage> live = current.readOrder();
        Set<String> failed = new LinkedHashSet<>();
        int keptInOldCopies = 0;
        for (ObjectStorage storage : current.deletionOrder()) {
            Set<String> notDeleted = storage.deleteAll(keys);
            if (live.contains(storage)) {
                failed.addAll(notDeleted);
            } else {
                keptInOldCopies += notDeleted.size();
            }
        }
        keys.forEach(locatedHolders::invalidate);
        if (keptInOldCopies > 0) {
            log.warn("{} file(s) could not be deleted from an old copy of the uploaded files; Remove old copies deletes them",
                keptInOldCopies);
        }
        return failed;
    }

    @Override
    public Stream<ListedObject> list(String prefix) {
        Stream<ListedObject> listed = Stream.empty();
        for (ObjectStorage storage : route.get().readOrder()) {
            Stream<ListedObject> stored = storage.list(prefix);
            listed = Stream.concat(listed, stored).onClose(stored::close);
        }
        return listed;
    }

    @Override
    public boolean hasCapacityFor(long bytes) {
        return route.get().writeTarget().hasCapacityFor(bytes);
    }

    @Override
    public Optional<String> readOwnershipMarker(String namespace) {
        return route.get().writeTarget().readOwnershipMarker(namespace);
    }

    @Override
    public boolean createOwnershipMarker(String namespace, String owner) {
        return route.get().writeTarget().createOwnershipMarker(namespace, owner);
    }

    @Override
    public ServedObject serve(String key) {
        if (!StorageFolders.servedByStorageUrl(key)) {
            return new ServedObject.Missing();
        }
        return holderOf(key).serve(key);
    }

    ObjectStorage holderOf(String key) {
        List<ObjectStorage> readOrder = route.get().readOrder();
        ObjectStorage last = readOrder.getLast();
        if (readOrder.size() == 1) {
            return last;
        }
        ObjectStorage located = locatedHolders.getIfPresent(key);
        if (located != null && readOrder.contains(located)) {
            return located;
        }
        for (ObjectStorage storage : readOrder.subList(0, readOrder.size() - 1)) {
            if (storage.exists(key)) {
                locatedHolders.put(key, storage);
                return storage;
            }
        }
        return last;
    }
}
