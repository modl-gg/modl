package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;

import com.buf.validate.FieldRules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.Descriptor;
import gg.modl.proto.fixtures.NetworkTimings;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import org.junit.jupiter.api.Test;

class NetworkLimitsTest {
    @Test
    void theModerationPageSizesMatchTheWireRules() {
        Descriptor event = ModerationStateEvent.getDescriptor();

        assertThat(rules(event, "frozen").getRepeated().getMaxItems()).isEqualTo(NetworkLimits.MODERATION_PAGE_ENTRIES);
        assertThat(rules(event, "staff").getRepeated().getMaxItems()).isEqualTo(NetworkLimits.MODERATION_PAGE_ENTRIES);
        assertThat(rules(event, "page").getUint32().getLt()).isEqualTo(NetworkLimits.MODERATION_MAX_PAGES);
        assertThat(rules(event, "page_count").getUint32().getLte()).isEqualTo(NetworkLimits.MODERATION_MAX_PAGES);
    }

    @Test
    void theVoiceRosterPageSizesMatchTheWireRules() {
        Descriptor event = VoiceMuteRosterEvent.getDescriptor();

        assertThat(rules(event, "entries").getRepeated().getMaxItems()).isEqualTo(NetworkLimits.VOICE_ROSTER_PAGE_SIZE);
        assertThat(rules(event, "chat_entries").getRepeated().getMaxItems()).isEqualTo(NetworkLimits.VOICE_ROSTER_PAGE_SIZE);
        assertThat(rules(event, "muted_commands").getRepeated().getMaxItems()).isEqualTo(NetworkLimits.MUTED_COMMANDS);
        assertThat(rules(event, "page").getUint32().getLt()).isEqualTo(NetworkLimits.VOICE_ROSTER_MAX_PAGES);
        assertThat(rules(event, "page_count").getUint32().getLte()).isEqualTo(NetworkLimits.VOICE_ROSTER_MAX_PAGES);
    }

    @Test
    void theHubRetiresASilentSourceAfterTheWindowTheMembersUse() {
        assertThat(NetworkLimits.RETIRE_AFTER).isEqualTo(NetworkTimings.moderationSourceRetirement());
    }

    @Test
    void theBurstCoversSeveralFullStates() {
        assertThat(NetworkLimits.MODERATION_PAGE_BURST).isGreaterThanOrEqualTo(2 * NetworkLimits.MODERATION_MAX_PAGES);
    }

    private static FieldRules rules(Descriptor event, String field) {
        return event.findFieldByName(field).getOptions().getExtension(ValidateProto.field);
    }
}
