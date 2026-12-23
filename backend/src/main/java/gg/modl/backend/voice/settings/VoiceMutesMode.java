package gg.modl.backend.voice.settings;

public enum VoiceMutesMode {
    ENFORCE,
    OFF;

    public boolean enforced() {
        return this == ENFORCE;
    }
}
