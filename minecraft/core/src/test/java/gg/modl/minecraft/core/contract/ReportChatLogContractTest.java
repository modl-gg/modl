package gg.modl.minecraft.core.contract;

import com.buf.validate.RepeatedRules;
import com.buf.validate.ValidateProto;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.proto.modl.v1.MinecraftCreateTicketRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReportChatLogContractTest {
    @Test
    void theReportChatLogFitsTheTicketWireContract() {
        RepeatedRules rules = MinecraftCreateTicketRequest.getDescriptor().findFieldByName("chat_messages")
                .getOptions().getExtension(ValidateProto.field).getRepeated();

        assertEquals(ChatMessageCache.REPORT_MAX_LINES, rules.getMaxItems());
        assertEquals(ChatMessageCache.REPORT_MAX_LINE_LENGTH, rules.getItems().getString().getMaxLen());
    }
}
