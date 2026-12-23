package gg.modl.backend.media.attach;

import gg.modl.backend.instance.MinecraftCredential;

public record MemberScope(MinecraftCredential credential, boolean filedTheTicket) {
    public static MemberScope filing(MinecraftCredential credential) {
        return new MemberScope(credential, true);
    }
}
