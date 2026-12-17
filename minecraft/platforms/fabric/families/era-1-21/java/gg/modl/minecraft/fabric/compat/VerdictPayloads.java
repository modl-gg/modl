package gg.modl.minecraft.fabric.compat;

import gg.modl.minecraft.modded.adapter.compat.VerdictPayload;

public final class VerdictPayloads {
    private VerdictPayloads() {
    }

    public static void listen() {
        PlayPayloads.serverbound().register(VerdictPayload.TYPE, VerdictPayload.CODEC);
    }
}
