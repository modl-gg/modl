package gg.modl.minecraft.replay.recording;

final class AwaitedTeleport {
    private static final int NO_ID = -1;
    private static final double LEGACY_HEIGHT_TOLERANCE = 0.1;

    private final int teleportId;
    private final double x;
    private final double y;
    private final double z;

    private AwaitedTeleport(int teleportId, double x, double y, double z) {
        this.teleportId = teleportId;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    static AwaitedTeleport untilConfirmed(int teleportId) {
        return new AwaitedTeleport(teleportId, Double.NaN, Double.NaN, Double.NaN);
    }

    static AwaitedTeleport untilEchoed(double x, double y, double z) {
        return new AwaitedTeleport(NO_ID, x, y, z);
    }

    boolean isConfirmedBy(int confirmedId) {
        return teleportId != NO_ID && teleportId == confirmedId;
    }

    boolean isEchoedBy(double sentX, double sentY, double sentZ) {
        return sentX == x && sentZ == z && Math.abs(sentY - y) < LEGACY_HEIGHT_TOLERANCE;
    }
}
