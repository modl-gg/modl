package gg.modl.chat.text;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

public final class BundledResource {
    private static final int BUFFER_SIZE = 8192;

    private BundledResource() {
    }

    public static byte[] bytes(Class<?> owner, String name) {
        InputStream resource = owner.getResourceAsStream(name);
        if (resource == null) {
            throw new IllegalStateException(name + " is missing from the chat rules library");
        }
        try (InputStream in = resource) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[BUFFER_SIZE];
            for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                bytes.write(buffer, 0, read);
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(name + " in the chat rules library cannot be read", e);
        }
    }
}
