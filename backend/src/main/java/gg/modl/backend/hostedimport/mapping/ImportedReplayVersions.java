package gg.modl.backend.hostedimport.mapping;

import gg.modl.backend.hostedimport.storage.ImportedKeyPlan.PlannedObject;
import java.util.OptionalInt;

@FunctionalInterface
public interface ImportedReplayVersions {
    OptionalInt formatVersion(PlannedObject replayFile);
}
