package gg.modl.minecraft.core.contract;

import com.buf.validate.FieldRules;
import com.buf.validate.ValidateProto;
import gg.modl.minecraft.core.impl.commands.staff.WatchPlayerCommand;
import gg.modl.proto.modl.v1.WatchPlayerRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WatchPlayerContractTest {
    @Test
    void theCommandAcceptsExactlyTheHoursAndReasonsTheBackendDoes() {
        assertEquals(WatchPlayerCommand.MIN_HOURS, rules("hours").getUint32().getGte());
        assertEquals(WatchPlayerCommand.MAX_HOURS, rules("hours").getUint32().getLte());
        assertEquals(WatchPlayerCommand.MAX_REASON_LENGTH, rules("reason").getString().getMaxLen());
    }

    private static FieldRules rules(String field) {
        return WatchPlayerRequest.getDescriptor().findFieldByName(field).getOptions().getExtension(ValidateProto.field);
    }
}
