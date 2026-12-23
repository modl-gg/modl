package gg.modl.minecraft.core.network.link;

import com.buf.validate.FieldRules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.FieldDescriptor;
import gg.modl.proto.modl.v1.ProxiedServer;
import gg.modl.proto.modl.v1.ProxyServersEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProxyServersContractTest {
    @Test
    void theReportedServerNameRuleIsTheOneInTheWireContract() {
        assertEquals(rules(ProxiedServer.getDescriptor().findFieldByName("name")).getString().getPattern(),
                "^" + ProxyServersReporter.SERVER_KEY_NAME.pattern() + "$");
    }

    @Test
    void theReportedAddressBoundIsTheOneInTheWireContract() {
        assertEquals(rules(ProxiedServer.getDescriptor().findFieldByName("address")).getString().getMaxBytes(),
                ProxyServersReporter.MAX_ADDRESS_LENGTH);
    }

    @Test
    void theReportedServerCountIsTheOneInTheWireContract() {
        assertEquals(rules(ProxyServersEvent.getDescriptor().findFieldByName("servers")).getRepeated().getMaxItems(),
                ProxyServersReporter.MAX_SERVERS);
    }

    private static FieldRules rules(FieldDescriptor field) {
        return field.getOptions().getExtension(ValidateProto.field);
    }
}
