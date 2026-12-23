package gg.modl.backend.serverkey.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.Descriptor;
import gg.modl.proto.modl.v1.CreateServerKeyRequest;
import gg.modl.proto.modl.v1.ProxiedServer;
import org.junit.jupiter.api.Test;

class ServerKeyNameContractTest {
    @Test
    void theServerKeyNameRuleIsTheOneInTheWireContract() {
        String rule = "^" + ServerKeyService.NAME.pattern() + "$";

        assertThat(namePattern(CreateServerKeyRequest.getDescriptor())).isEqualTo(rule);
        assertThat(namePattern(ProxiedServer.getDescriptor())).isEqualTo(rule);
    }

    private static String namePattern(Descriptor message) {
        return message.findFieldByName("name").getOptions().getExtension(ValidateProto.field).getString().getPattern();
    }
}
