package gg.modl.minecraft.replay.format;

import java.io.IOException;

interface LegacyRecordSink {
    LegacyRecordSink NONE = new LegacyRecordSink() {
        @Override
        public void boundary() {
        }

        @Override
        public void record(int type) {
        }
    };

    void boundary() throws IOException;

    void record(int type) throws IOException;
}
