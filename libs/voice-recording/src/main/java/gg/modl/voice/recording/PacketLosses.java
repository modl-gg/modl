package gg.modl.voice.recording;

import java.util.logging.Logger;

final class PacketLosses {
    private final int dropped;
    private final int invalid;
    private final int undecryptable;

    PacketLosses(int dropped, int invalid, int undecryptable) {
        this.dropped = dropped;
        this.invalid = invalid;
        this.undecryptable = undecryptable;
    }

    void logTo(Logger logger, String speaker) {
        if (dropped + invalid + undecryptable == 0) return;
        logger.fine("[voice] Lost packets of " + speaker + ": " + dropped + " late, " + invalid + " invalid, and " + undecryptable + " undecryptable");
    }
}
