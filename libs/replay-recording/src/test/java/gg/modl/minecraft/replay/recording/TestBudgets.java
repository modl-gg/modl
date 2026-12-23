package gg.modl.minecraft.replay.recording;

import gg.modl.evidence.budget.EvidenceKind;
import gg.modl.evidence.budget.EvidenceMemoryBudget;
import gg.modl.evidence.budget.EvidenceShare;

final class TestBudgets {
    private TestBudgets() {
    }

    static EvidenceShare share(long bytes) {
        return EvidenceMemoryBudget.unclamped().share(EvidenceKind.REPLAY, bytes);
    }
}
