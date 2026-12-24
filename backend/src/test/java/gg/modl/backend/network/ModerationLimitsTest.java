package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;

import com.buf.validate.FieldRules;
import com.buf.validate.ValidateProto;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import org.junit.jupiter.api.Test;

class ModerationLimitsTest {
    @Test
    void thePageSizesMatchTheWireRules() {
        assertThat(rules("frozen").getRepeated().getMaxItems()).isEqualTo(NetworkLimits.MODERATION_PAGE_ENTRIES);
        assertThat(rules("staff").getRepeated().getMaxItems()).isEqualTo(NetworkLimits.MODERATION_PAGE_ENTRIES);
        assertThat(rules("page").getUint32().getLt()).isEqualTo(NetworkLimits.MODERATION_MAX_PAGES);
        assertThat(rules("page_count").getUint32().getLte()).isEqualTo(NetworkLimits.MODERATION_MAX_PAGES);
    }

    @Test
    void theBurstCoversSeveralFullStates() {
        assertThat(NetworkLimits.MODERATION_PAGE_BURST).isGreaterThanOrEqualTo(2 * NetworkLimits.MODERATION_MAX_PAGES);
    }

    private static FieldRules rules(String field) {
        return ModerationStateEvent.getDescriptor().findFieldByName(field).getOptions().getExtension(ValidateProto.field);
    }
}
