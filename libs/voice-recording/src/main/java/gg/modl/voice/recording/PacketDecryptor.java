package gg.modl.voice.recording;

import java.io.IOException;

public interface PacketDecryptor {
    byte[] decrypt(byte[] data, int offset, int length) throws IOException;
}
