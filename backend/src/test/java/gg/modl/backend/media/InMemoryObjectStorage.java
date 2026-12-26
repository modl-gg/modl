package gg.modl.backend.media;

import com.google.protobuf.ByteString;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.storage.ListedObject;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.ServedObject;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.storage.UploadTarget;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

public final class InMemoryObjectStorage implements ObjectStorage {
    private static final Instant MODIFIED = Instant.parse("2026-01-01T00:00:00Z");

    private final Map<String, Content> objects = new TreeMap<>();
    private Runnable beforeWrite = () -> { };

    public void beforeNextWrite(Runnable action) {
        beforeWrite = () -> {
            beforeWrite = () -> { };
            action.run();
        };
    }

    public void put(String key, byte[] content) {
        objects.put(key, new Content(ByteString.copyFrom(content), StoredObject.DEFAULT_CONTENT_TYPE));
    }

    public void remove(String key) {
        objects.remove(key);
    }

    public Set<String> keys() {
        return new TreeSet<>(objects.keySet());
    }

    public byte[] content(String key) {
        return Optional.ofNullable(objects.get(key)).orElseThrow().bytes().toByteArray();
    }

    @Override
    public boolean exists(String key) {
        return objects.containsKey(key);
    }

    @Override
    public Optional<StoredObject> stat(String key) {
        return Optional.ofNullable(objects.get(key))
            .map(content -> new StoredObject(key, content.bytes().size(), content.contentType(), MODIFIED));
    }

    @Override
    public InputStream read(String key) {
        Content content = objects.get(key);
        if (content == null) {
            throw new ResourceNotFoundException("Object not found");
        }
        return content.bytes().newInput();
    }

    @Override
    public void write(String key, InputStream data, long contentLength, String contentType) {
        beforeWrite.run();
        try {
            objects.put(key, new Content(ByteString.readFrom(data), contentType));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Set<String> deleteAll(Collection<String> keys) {
        keys.forEach(objects::remove);
        return Set.of();
    }

    @Override
    public Stream<ListedObject> list(String prefix) {
        return objects.entrySet().stream()
            .filter(entry -> entry.getKey().startsWith(prefix))
            .map(entry -> new ListedObject(entry.getKey(), entry.getValue().bytes().size(), MODIFIED));
    }

    @Override
    public boolean hasCapacityFor(long bytes) {
        return true;
    }

    @Override
    public UploadTarget presignUpload(String key, String contentType, long contentLength) {
        throw new UnsupportedOperationException();
    }

    @Override
    public String publicUrl(String key) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ServedObject serve(String key) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<String> keyFromPublicUrl(String url) {
        return Optional.empty();
    }

    @Override
    public String publicBaseUrl() {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<String> readOwnershipMarker(String namespace) {
        return Optional.empty();
    }

    @Override
    public boolean createOwnershipMarker(String namespace, String owner) {
        return true;
    }

    private record Content(ByteString bytes, String contentType) {
    }
}
