package gg.modl.backend.support;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.serverkey.ServerKeyScope;

public final class TestCredentials {
    private TestCredentials() {
    }

    public static MinecraftCredential member(String name) {
        return MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, name + "-key", name);
    }
}
