package gg.modl.voice.format;

import com.buf.validate.FieldRules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.Descriptor;
import gg.modl.proto.modl.v1.MinecraftCreateTicketRequest;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceExemptionQuery;
import gg.modl.proto.modl.v1.VoiceStaffCaptureRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VoiceCaptureLimitsContractTest {
    @Test
    void aTicketCarriesAtMostTheVoiceClipsTheWireAccepts() {
        assertEquals(rules(MinecraftCreateTicketRequest.getDescriptor(), "voice_clip_ids").getRepeated().getMaxItems(),
                VoiceCaptureLimits.CLIPS_PER_TICKET);
    }

    @Test
    void aStaffCaptureReasonIsAsLongAsTheWireAccepts() {
        assertEquals(rules(VoiceStaffCaptureRequest.getDescriptor(), "reason").getString().getMaxLen(),
                VoiceCaptureLimits.REASON_CODE_POINTS);
    }

    @Test
    void aTicketIdIsAsLongAsTheWireAccepts() {
        assertEquals(rules(VoiceStaffCaptureRequest.getDescriptor(), "ticket_id").getString().getMaxLen(),
                VoiceCaptureLimits.TICKET_ID_LENGTH);
        assertEquals(rules(VoiceCaptureRequest.getDescriptor(), "ticket_id").getString().getMaxLen(),
                VoiceCaptureLimits.TICKET_ID_LENGTH);
    }

    @Test
    void anExemptionQueryAsksForAtMostThePlayersTheWireAccepts() {
        assertEquals(rules(VoiceExemptionQuery.getDescriptor(), "player_uuids").getRepeated().getMaxItems(),
                VoiceCaptureLimits.EXEMPTION_QUERY_PLAYERS);
    }

    private static FieldRules rules(Descriptor message, String field) {
        return message.findFieldByName(field).getOptions().getExtension(ValidateProto.field);
    }
}
