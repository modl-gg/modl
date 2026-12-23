package gg.modl.backend.hostedimport.service;

import gg.modl.backend.hostedimport.model.ImportBlocker;
import gg.modl.backend.hostedimport.model.ImportJob;
import java.util.List;
import java.util.Optional;

public record ImportStateView(Optional<ImportJob> job, boolean eligible, List<ImportBlocker> blockers, int maxChunkBytes) {
    public ImportStateView {
        blockers = List.copyOf(blockers);
    }
}
