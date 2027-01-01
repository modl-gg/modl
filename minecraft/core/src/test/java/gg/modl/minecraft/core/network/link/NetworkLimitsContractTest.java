package gg.modl.minecraft.core.network.link;

import com.buf.validate.FieldRules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.Descriptor;
import gg.modl.minecraft.core.network.ModerationPages;
import gg.modl.proto.fixtures.NetworkTimings;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NetworkLimitsContractTest {
    @Test
    void moderationPagesFillExactlyWhatTheWireAllows() {
        Descriptor event = ModerationStateEvent.getDescriptor();

        assertEquals(ModerationPages.PAGE_ENTRIES, rules(event, "frozen").getRepeated().getMaxItems());
        assertEquals(ModerationPages.PAGE_ENTRIES, rules(event, "staff").getRepeated().getMaxItems());
        assertEquals(ModerationPages.MAX_PAGES, rules(event, "page").getUint32().getLt());
        assertEquals(ModerationPages.MAX_PAGES, rules(event, "page_count").getUint32().getLte());
    }

    @Test
    void voiceRosterPagesFillExactlyWhatTheWireAllows() {
        Descriptor event = VoiceMuteRosterEvent.getDescriptor();

        assertEquals(MuteRosterPages.PAGE_SIZE, rules(event, "entries").getRepeated().getMaxItems());
        assertEquals(MuteRosterPages.PAGE_SIZE, rules(event, "chat_entries").getRepeated().getMaxItems());
        assertEquals(MuteRosterPages.MAX_MUTED_COMMANDS, rules(event, "muted_commands").getRepeated().getMaxItems());
        assertEquals(MuteRosterPages.MAX_COMMAND_LENGTH,
                rules(event, "muted_commands").getRepeated().getItems().getString().getMaxLen());
        assertEquals(MuteRosterPages.MAX_PAGES, rules(event, "page").getUint32().getLt());
        assertEquals(MuteRosterPages.MAX_PAGES, rules(event, "page_count").getUint32().getLte());
    }

    @Test
    void aMemberKeepsASilentSourceAsLongAsTheHubDoes() {
        assertEquals(NetworkTimings.moderationSourceRetirement().toMillis(), HubModerationSources.RETIRE_AFTER_MILLIS);
    }

    private static FieldRules rules(Descriptor event, String field) {
        return event.findFieldByName(field).getOptions().getExtension(ValidateProto.field);
    }
}
