package gg.modl.minecraft.core.contract;

import com.buf.validate.ValidateProto;
import gg.modl.minecraft.api.http.request.TicketLimits;
import gg.modl.proto.modl.v1.MinecraftCreateTicketRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TicketLimitsContractTest {
    @Test
    void theTicketLimitsMatchTheTicketWireContract() {
        assertEquals(maxLength("subject"), TicketLimits.SUBJECT);
        assertEquals(maxLength("description"), TicketLimits.DESCRIPTION);
        assertEquals(maxLength("created_server"), TicketLimits.CREATED_SERVER);
    }

    private static long maxLength(String field) {
        return MinecraftCreateTicketRequest.getDescriptor().findFieldByName(field)
                .getOptions().getExtension(ValidateProto.field).getString().getMaxLen();
    }
}
