package gg.modl.backend.livemoderation.settings;

public enum LiveChatMode {
    OFF,
    MEASURE,
    OBSERVE,
    ACT;

    public boolean ingests() {
        return this != OFF;
    }

    public boolean opensEpisodes() {
        return this == OBSERVE || this == ACT;
    }

    public boolean mayAct() {
        return this == ACT;
    }
}
