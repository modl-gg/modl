package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.realtime.config.RealtimeProperties;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RequestLaneTest {
    private static final Set<RequestLane> STRANGERS = EnumSet.complementOf(
        EnumSet.of(RequestLane.LOGIN, RequestLane.PLUGIN, RequestLane.PANEL));
    private static final int THREADS_THAT_CAN_BLOCK_ON_JAVA_21 = 256;

    @Test
    void strangersCannotBlockEveryThread() {
        int transfers = STRANGERS.stream().filter(lane -> lane != RequestLane.REALTIME).mapToInt(RequestLane::getSlots).sum();
        int blocked = transfers + UnreadBodies.DRAINS + new RealtimeProperties().getMaxUnauthenticatedConnections();

        assertThat(blocked).isLessThan(THREADS_THAT_CAN_BLOCK_ON_JAVA_21);
    }

    @Test
    void everyLaneThatTakesFilesIsPaced() {
        assertThat(Arrays.stream(RequestLane.values()).filter(RequestLane::streams)).contains(RequestLane.TRANSFER, RequestLane.PLUGIN_UPLOAD);
    }

    @Test
    void strangersGetAtMostAQuarterOfTheMemory() {
        assertThat(STRANGERS.stream().mapToInt(RequestLane::getMemoryPercent).sum()).isLessThanOrEqualTo(25);
    }

    @Test
    void oneNetworkNeverFillsALaneForStrangers() {
        assertThat(Arrays.stream(RequestLane.values()).filter(STRANGERS::contains))
            .allSatisfy(lane -> assertThat(lane.getSlotsPerNetwork() * 4).isLessThanOrEqualTo(lane.getSlots()));
    }
}
