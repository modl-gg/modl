package gg.modl.backend.storage.backend;

import com.github.benmanes.caffeine.cache.Cache;
import gg.modl.backend.infrastructure.util.Caches;
import gg.modl.backend.storage.ListedObject;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.ServedObject;
import gg.modl.backend.storage.StorageLocation;
import gg.modl.backend.storage.StorageWriteTarget;
import gg.modl.backend.storage.StorageType;
import gg.modl.backend.storage.StorageUrlEligibility;
import gg.modl.backend.storage.StorageUnavailableException;
import gg.modl.backend.storage.StorageUnreachableException;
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
public class SwitchableObjectStorage implements ObjectStorage, StorageLocation, StorageWriteTarget {
    private static final long LOCATED_KEYS = 10_000;

    private final AtomicReference<StorageRoute> route;
    private final AtomicReference<List<Function<String, Optional<String>>>> formerUrlParsers =
        new AtomicReference<>(List.of());
    private final Cache<String, ObjectStorage> locatedHolders = Caches.newBuilder().maximumSize(LOCATED_KEYS).build();
    private final UnansweredBackends unanswered;

    SwitchableObjectStorage(StorageRoute initial) {
        this(initial, new UnansweredBackends());
    }

    SwitchableObjectStorage(StorageRoute initial, UnansweredBackends unanswered) {
        this.route = new AtomicReference<>(initial);
        this.unanswered = unanswered;
    }

    StorageRoute route() {
        return route.get();
    }

    void use(StorageRoute next) {
        route.set(next);
        locatedHolders.invalidateAll();
        unanswered.forgetAll();
    }

    void recognizeFormerUrls(List<Function<String, Optional<String>>> parsers) {
        formerUrlParsers.set(List.copyOf(parsers));
    }

    @Override
    public boolean writesToLocalDisk() {
        return route.get().writeKind() == StorageType.LOCAL;
    }

    @Override
    public ObjectStorage writeTarget() {
        return route.get().writeTarget();
    }

    @Override
    public UploadTarget presignUpload(String key, String contentType, long contentLength) {
        return route.get().writeTarget().presignUpload(key, contentType, contentLength);
    }

    @Override
    public String publicUrl(String key) {
        if (!StorageUrlEligibility.servedByStorageUrl(key)) {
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
        return locate(route.get().readOrder(), key).isPresent();
    }

    @Override
    public Optional<StoredObject> stat(String key) {
        return locate(route.get().readOrder(), key).map(Located::object);
    }

    @Override
    public InputStream read(String key) {
        ObjectStorage holder = holderOf(key);
        try {
            return holder.read(key);
        } catch (StorageUnreachableException e) {
            unanswered.pause(holder, e);
            throw new StorageUnavailableException(UnansweredBackends.PAUSE);
        }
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
            if (live.contains(storage)) {
                failed.addAll(deleteFromLive(storage, keys));
            } else {
                keptInOldCopies += deleteFromOldCopy(storage, keys);
            }
        }
        keys.forEach(locatedHolders::invalidate);
        if (keptInOldCopies > 0) {
            log.warn("{} file(s) could not be deleted from an old copy of the uploaded files; Remove old copies deletes them",
                keptInOldCopies);
        }
        return failed;
    }

    private static Collection<String> deleteFromLive(ObjectStorage storage, Collection<String> keys) {
        try {
            return storage.deleteAll(keys);
        } catch (StorageUnreachableException e) {
            log.warn("{} file(s) could not be deleted because the file storage did not answer: {}", keys.size(), e.toString());
            return keys;
        }
    }

    private int deleteFromOldCopy(ObjectStorage storage, Collection<String> keys) {
        if (!unanswered.answers(storage)) {
            return keys.size();
        }
        try {
            return storage.deleteAll(keys).size();
        } catch (StorageUnreachableException e) {
            unanswered.pause(storage, e);
            return keys.size();
        }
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
        if (!StorageUrlEligibility.servedByStorageUrl(key)) {
            return new ServedObject.Missing();
        }
        return holderOf(key).serve(key);
    }

    @Override
    public ServedObject serveDownload(String key, String fileName) {
        if (!StorageUrlEligibility.servedByStorageUrl(key)) {
            return new ServedObject.Missing();
        }
        return holderOf(key).serveDownload(key, fileName);
    }

    ObjectStorage holderOf(String key) {
        List<ObjectStorage> readOrder = route.get().readOrder();
        ObjectStorage last = readOrder.getLast();
        if (readOrder.size() == 1) {
            return last;
        }
        ObjectStorage cached = locatedHolders.getIfPresent(key);
        if (cached != null && readOrder.contains(cached) && unanswered.answers(cached)) {
            return cached;
        }
        Optional<Located> located = locate(readOrder, key);
        located.ifPresent(found -> locatedHolders.put(key, found.holder()));
        return located.map(Located::holder).orElse(last);
    }

    private Optional<Located> locate(List<ObjectStorage> readOrder, String key) {
        boolean skipped = false;
        for (ObjectStorage storage : readOrder) {
            if (!unanswered.answers(storage)) {
                skipped = true;
                continue;
            }
            Optional<StoredObject> stored;
            try {
                stored = storage.stat(key);
            } catch (StorageUnreachableException e) {
                unanswered.pause(storage, e);
                skipped = true;
                continue;
            }
            if (stored.isPresent()) {
                return Optional.of(new Located(storage, stored.get()));
            }
        }
        if (skipped) {
            throw new StorageUnavailableException(UnansweredBackends.PAUSE);
        }
        return Optional.empty();
    }

    private record Located(ObjectStorage holder, StoredObject object) {
    }
}
