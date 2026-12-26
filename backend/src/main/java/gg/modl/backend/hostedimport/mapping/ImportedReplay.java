package gg.modl.backend.hostedimport.mapping;

import gg.modl.backend.replay.data.ReplayDocument;

public sealed interface ImportedReplay {
    record Stored(ReplayDocument replay) implements ImportedReplay {
    }

    record RefusedFile(String storageKey) implements ImportedReplay {
    }
}
