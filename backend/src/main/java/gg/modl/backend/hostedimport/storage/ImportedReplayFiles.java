package gg.modl.backend.hostedimport.storage;

import gg.modl.backend.hostedimport.model.ImportFailure;
import gg.modl.backend.hostedimport.model.ImportReason;
import gg.modl.backend.hostedimport.storage.ImportedKeyPlan.PlannedObject;
import gg.modl.backend.replay.service.ReplayFileCheck;
import gg.modl.backend.replay.service.ReplayFileValidator;
import gg.modl.backend.replay.service.ReplayValidationGate;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageKeyUtils;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ImportedReplayFiles {
    private final ImportedFileWriter fileWriter;
    private final ReplayFileValidator validator;
    private final ReplayValidationGate validationGate;
    private final StorageDeletionService storageDeletionService;

    public ReplayFileVerdict check(Server server, PlannedObject replayFile) {
        Optional<ReplayFileCheck> scanned = scan(replayFile);
        if (scanned.isEmpty()) {
            return new ReplayFileVerdict.Missing();
        }
        ReplayFileCheck check = scanned.get();
        if (check.problem() == null) {
            return new ReplayFileVerdict.Kept(check.formatVersion());
        }
        log.info("An imported replay was not kept because it fails the replay check: {}", check.problem());
        if (!StorageKeyUtils.belongsTo(replayFile.localKey(), MediaCategory.REPLAY)) {
            return new ReplayFileVerdict.Refused(false);
        }
        storageDeletionService.delete(server, List.of(replayFile.localKey()));
        return new ReplayFileVerdict.Refused(true);
    }

    private Optional<ReplayFileCheck> scan(PlannedObject replayFile) {
        ReplayValidationGate.Permit permit = enterGate();
        try {
            return fileWriter.readStored(replayFile, validator::checkAnyVersion);
        } finally {
            permit.close();
        }
    }

    private ReplayValidationGate.Permit enterGate() {
        try {
            return validationGate.enter();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ImportFailure(ImportReason.CANCELLED, e);
        }
    }
}
