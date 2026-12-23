package gg.modl.voice.recording;

final class Slab {
    static final int BYTES = 64 * 1024;

    final byte[] bytes = new byte[BYTES];
    int pins;
    boolean released;
}
