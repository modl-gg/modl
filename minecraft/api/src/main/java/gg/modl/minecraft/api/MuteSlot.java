package gg.modl.minecraft.api;

public enum MuteSlot {
    CHAT,
    VOICE;

    public boolean heldBy(SimplePunishment punishment) {
        return this == CHAT ? punishment.mutesChat() : punishment.mutesVoice();
    }
}
