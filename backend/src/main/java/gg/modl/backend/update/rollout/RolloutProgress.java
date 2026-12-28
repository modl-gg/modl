package gg.modl.backend.update.rollout;

import gg.modl.backend.update.state.StoredRollout;

public record RolloutProgress(StoredRollout rollout, boolean panelReady) {
}
