package gg.modl.backend.player.repository;

import java.util.List;

public record ImportBatchResult(int created, int merged, int skipped, List<ImportedPunishment> punishments) {
    public ImportBatchResult {
        punishments = List.copyOf(punishments);
    }
}
