package gg.modl.voice.recording;

interface RecordVisitor {
    void record(long arrivalMs, int flags, byte[] data, int offset, int length);
}
