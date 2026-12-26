package gg.modl.backend.media;

import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StoredObject;
import java.io.InputStream;

public final class StoredMediaFile {
    private final ObjectStorage storage;
    private final StoredObject object;

    public StoredMediaFile(ObjectStorage storage, StoredObject object) {
        this.storage = storage;
        this.object = object;
    }

    public long size() {
        return object.size();
    }

    public InputStream open() {
        return storage.read(object.key());
    }
}
