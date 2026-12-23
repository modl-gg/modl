package gg.modl.backend.livemoderation.repository;

public enum EpisodeDecision {
    PENDING,
    AGREED,
    DISAGREED,
    UNREVIEWED;

    public boolean decided() {
        return this == AGREED || this == DISAGREED;
    }
}
