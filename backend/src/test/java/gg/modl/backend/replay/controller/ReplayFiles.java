package gg.modl.backend.replay.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.media.StoredMediaFile;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StoredObject;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

record ReplayFiles(ObjectStorage storage, StoredMediaFile file) {
    private static final String KEY = "modl_instance/replays/r1.modlreplay";

    static ReplayFiles served(String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        ObjectStorage storage = mock(ObjectStorage.class);
        when(storage.read(KEY)).thenAnswer(call -> new ByteArrayInputStream(bytes));
        return new ReplayFiles(storage, new StoredMediaFile(storage, new StoredObject(KEY, bytes.length,
            StoredObject.DEFAULT_CONTENT_TYPE, Instant.parse("2026-11-24T10:00:00Z"))));
    }

    void assertReadTimes(int count) {
        verify(storage, times(count)).read(anyString());
    }
}
