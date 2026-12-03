package gg.modl.minecraft.replay.recording;

import com.github.retrooper.packetevents.protocol.player.User;
import org.jspecify.annotations.Nullable;

public final class RecordingPlacement {
    private static final int FALLBACK_HEIGHT = 256;

    private final String worldKey;
    private final String worldName;
    private final @Nullable User user;
    private final int entityId;

    public RecordingPlacement(String worldKey, String worldName, @Nullable User user, int entityId) {
        this.worldKey = worldKey;
        this.worldName = worldName;
        this.user = user;
        this.entityId = entityId;
    }

    void place(Recording recording) {
        int minY = user == null ? 0 : user.getMinWorldHeight();
        int height = user == null ? FALLBACK_HEIGHT : user.getTotalWorldHeight();
        boolean fallbackSky = !WorldPackets.NETHER.equals(worldKey) && !WorldPackets.END.equals(worldKey);
        boolean skyLight = (user != null && user.getDimensionType() != null) ? user.getDimensionType().hasSkyLight() : fallbackSky;
        recording.enterWorld(worldKey, worldName, minY, height, skyLight, user == null ? null : user.getDimensionType(), entityId);
    }
}
