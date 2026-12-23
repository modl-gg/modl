package gg.modl.minecraft.replay.recording;

import gg.modl.evidence.budget.MemoryLeases;

final class LeasedSnapshot {
    private final RecordingSnapshot snapshot;
    private final MemoryLeases memory;
    private final MemoryLeases.Lease lease;

    LeasedSnapshot(RecordingSnapshot snapshot, MemoryLeases memory, MemoryLeases.Lease lease) {
        this.snapshot = snapshot;
        this.memory = memory;
        this.lease = lease;
    }

    RecordingSnapshot snapshot() {
        return snapshot;
    }

    void release() {
        memory.release(lease);
    }
}
