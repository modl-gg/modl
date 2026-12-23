package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;

import com.buf.validate.ValidateProto;
import gg.modl.proto.modl.v1.HostedPlayersEvent;
import org.junit.jupiter.api.Test;

class HostedPlayerLimitsTest {
    @Test
    void theEventSizesMatchTheWireRules() {
        assertThat(maxItems("joined_uuids")).isEqualTo(NetworkLimits.HOSTED_UUIDS_PER_EVENT);
        assertThat(maxItems("left_uuids")).isEqualTo(NetworkLimits.HOSTED_UUIDS_PER_EVENT);
        assertThat(maxItems("placements")).isEqualTo(NetworkLimits.PLACEMENTS_PER_EVENT);
    }

    @Test
    void theBurstCoversTheSnapshotOfAFullConnection() {
        int joinedEvents = (NetworkLimits.HOSTED_PLAYERS_PER_CONNECTION + NetworkLimits.HOSTED_UUIDS_PER_EVENT - 1)
            / NetworkLimits.HOSTED_UUIDS_PER_EVENT;
        int placementEvents = (NetworkLimits.HOSTED_PLAYERS_PER_CONNECTION + NetworkLimits.PLACEMENTS_PER_EVENT - 1)
            / NetworkLimits.PLACEMENTS_PER_EVENT;

        assertThat(NetworkLimits.HOSTED_PLAYER_EVENT_BURST).isGreaterThanOrEqualTo(joinedEvents + placementEvents);
    }

    private static long maxItems(String field) {
        return HostedPlayersEvent.getDescriptor().findFieldByName(field).getOptions()
            .getExtension(ValidateProto.field).getRepeated().getMaxItems();
    }
}
