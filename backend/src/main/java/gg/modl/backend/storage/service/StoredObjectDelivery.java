package gg.modl.backend.storage.service;

import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.ServedObject;
import gg.modl.backend.storage.repository.StorageFileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StoredObjectDelivery {
    private final ObjectStorage storage;
    private final StorageFileRepository storageFileRepository;

    public ServedObject view(String key) {
        return recorded(key, storage.serve(key));
    }

    public ServedObject download(String key) {
        return recorded(key, storage.serveDownload(key, StorageKeyUtils.originalFileName(key)));
    }

    private ServedObject recorded(String key, ServedObject served) {
        return served instanceof ServedObject.Redirect && storageFileRepository.findByKey(key).isEmpty()
            ? new ServedObject.Missing()
            : served;
    }
}
