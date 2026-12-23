package gg.modl.backend.livemoderation.watch;

public record WatchRequest(int hours, String reason) {
    public static final int MIN_HOURS = 1;
    public static final int MAX_HOURS = 72;
}
