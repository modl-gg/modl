package gg.modl.backend.livemoderation.settings;

public enum LiveVoiceMode {
    OFF,
    MEASURE,
    OBSERVE;

    public boolean processes() {
        return this != OFF;
    }

    public boolean opensEpisodes() {
        return this == OBSERVE;
    }
}
