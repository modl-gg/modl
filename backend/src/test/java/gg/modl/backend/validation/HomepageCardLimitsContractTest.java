package gg.modl.backend.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.buf.validate.FieldRules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.Descriptor;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.proto.modl.v1.HomepageCardDraft;
import gg.modl.proto.modl.v1.HomepageCardsUpdate;
import org.junit.jupiter.api.Test;

class HomepageCardLimitsContractTest {
    @Test
    void importedCardsFollowTheLimitsOfTheEditor() {
        Descriptor card = HomepageCardDraft.getDescriptor();

        assertThat(maxLength(card, "title")).isEqualTo(RequestValidationLimits.HOMEPAGE_CARD_TITLE_MAX_LENGTH);
        assertThat(maxLength(card, "description")).isEqualTo(RequestValidationLimits.HOMEPAGE_CARD_DESCRIPTION_MAX_LENGTH);
        assertThat(maxLength(card, "action_url")).isEqualTo(RequestValidationLimits.HOMEPAGE_CARD_URL_MAX_LENGTH);
        assertThat(rulesOf(HomepageCardsUpdate.getDescriptor(), "cards").getRepeated().getMaxItems())
            .isEqualTo(RequestValidationLimits.HOMEPAGE_CARDS_MAX_ENTRIES);
    }

    private static long maxLength(Descriptor message, String field) {
        return rulesOf(message, field).getString().getMaxLen();
    }

    private static FieldRules rulesOf(Descriptor message, String field) {
        return message.findFieldByName(field).getOptions().getExtension(ValidateProto.field);
    }
}
