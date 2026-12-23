package gg.modl.backend.livemoderation.repository;

public record OutcomeCounts(int decided, int agreed) {
    public static final OutcomeCounts NONE = new OutcomeCounts(0, 0);
}
