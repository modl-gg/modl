package gg.modl.minecraft.core.voice;

import java.io.IOException;

public interface VoicePacketDecryptor {
    byte[] decrypt(byte[] data, int offset, int length) throws IOException;
}
