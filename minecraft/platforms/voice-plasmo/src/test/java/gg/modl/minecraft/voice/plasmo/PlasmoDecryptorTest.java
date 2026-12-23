package gg.modl.minecraft.voice.plasmo;

import gg.modl.minecraft.core.voice.VoicePacketDecryptor;
import org.junit.jupiter.api.Test;
import su.plo.voice.api.encryption.Encryption;
import su.plo.voice.api.encryption.EncryptionException;

import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlasmoDecryptorTest {
    @Test
    void theDecryptorHandsPlasmoOnlyThePacketBytes() throws IOException {
        VoicePacketDecryptor decryptor = PlasmoServerAddon.decryptorOf(new ReversingEncryption());

        byte[] decrypted = decryptor.decrypt(new byte[] {9, 1, 2, 3, 9}, 1, 3);

        assertArrayEquals(new byte[] {3, 2, 1}, decrypted);
    }

    @Test
    void aPacketPlasmoCannotDecryptIsAnIoFailure() {
        VoicePacketDecryptor decryptor = PlasmoServerAddon.decryptorOf(new ReversingEncryption());

        assertThrows(IOException.class, () -> decryptor.decrypt(new byte[0], 0, 0));
    }

    private static final class ReversingEncryption implements Encryption {
        @Override
        public byte[] encrypt(byte[] data) {
            return reversed(data);
        }

        @Override
        public byte[] decrypt(byte[] data) throws EncryptionException {
            if (data.length == 0) throw new EncryptionException("empty");
            return reversed(data);
        }

        @Override
        public void updateKeyData(byte[] keyData) {
        }

        @Override
        public SecretKeySpec getKey() {
            return new SecretKeySpec(new byte[16], "AES");
        }

        @Override
        public String getName() {
            return "reversing";
        }

        private static byte[] reversed(byte[] data) {
            byte[] copy = Arrays.copyOf(data, data.length);
            for (int left = 0, right = copy.length - 1; left < right; left++, right--) {
                byte held = copy[left];
                copy[left] = copy[right];
                copy[right] = held;
            }
            return copy;
        }
    }
}
