package gg.modl.backend.hostedimport.storage;

import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.storage.ImportedKeyPlan.PlannedObject;
import gg.modl.backend.replay.service.ReplayFileCheck;
import gg.modl.backend.replay.service.ReplayFileValidator;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.service.StorageDeletionService;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.OptionalInt;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ImportedReplayFiles {
    private final ObjectStorage objectStorage;
    private final ImportedFileWriter fileWriter;
    private final ReplayFileValidator validator;
    private final StorageDeletionService storageDeletionService;

    public OptionalInt formatVersion(Server server, PlannedObject replayFile) {
        if (!exists(replayFile.localKey())) {
            return OptionalInt.empty();
        }
        ReplayFileCheck check = check(replayFile.localKey());
        if (check.problem() == null) {
            return OptionalInt.of(check.formatVersion());
        }
        log.info("An imported replay was not kept because it fails the replay check: {}", check.problem());
        if (fileWriter.isStored(replayFile)) {
            storageDeletionService.delete(server, List.of(replayFile.localKey()));
        }
        return OptionalInt.empty();
    }

    private boolean exists(String storageKey) {
        try {
            return objectStorage.exists(storageKey);
        } catch (RuntimeException e) {
            throw new ImportFailure(ImportReason.STORAGE_UNAVAILABLE, e);
        }
    }

    private ReplayFileCheck check(String storageKey) {
        try (InputStream file = objectStorage.read(storageKey)) {
            return validator.checkAnyVersion(file);
        } catch (IOException | UncheckedIOException e) {
            throw new ImportFailure(ImportReason.STORAGE_UNAVAILABLE, e);
        }
    }
}
