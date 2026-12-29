package gg.modl.minecraft.core.embedded.payload;

import gg.modl.update.state.VerifiedCopy;

public final class VerifiedArchive implements AutoCloseable {
    private final EmbeddedPayload payload;
    private final VerifiedCopy copy;

    VerifiedArchive(EmbeddedPayload payload, VerifiedCopy copy) {
        this.payload = payload;
        this.copy = copy;
    }

    public EmbeddedPayload payload() {
        return payload;
    }

    @Override
    public void close() {
        copy.close();
    }
}
