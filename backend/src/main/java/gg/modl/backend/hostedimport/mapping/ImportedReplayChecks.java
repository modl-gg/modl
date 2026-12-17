package gg.modl.backend.hostedimport.mapping;

import gg.modl.backend.hostedimport.storage.ImportedKeyPlan.PlannedObject;
import gg.modl.backend.hostedimport.storage.ReplayFileVerdict;

@FunctionalInterface
public interface ImportedReplayChecks {
    ReplayFileVerdict check(PlannedObject replayFile);
}
