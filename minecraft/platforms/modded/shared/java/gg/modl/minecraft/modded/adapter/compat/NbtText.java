package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Base64;

final class NbtText {
    private NbtText() {
    }

    static String write(CompoundTag tag) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            NbtIo.write(tag, output);
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    static CompoundTag read(String text) throws IOException {
        byte[] bytes = Base64.getDecoder().decode(text);
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes))) {
            return NbtIo.read(input);
        }
    }
}
