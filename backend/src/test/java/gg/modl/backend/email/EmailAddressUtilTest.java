package gg.modl.backend.email;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.ticket.form.FormExamples;
import gg.modl.backend.ticket.form.FormExamples.EmailExamples;
import java.io.IOException;
import org.junit.jupiter.api.Test;

class EmailAddressUtilTest {
    @Test
    void addressesAreJudgedLikeOnThePublicPages() throws IOException {
        EmailExamples examples = FormExamples.load().emails();

        assertThat(examples.accepted()).allMatch(EmailAddressUtil::isValid);
        assertThat(examples.refused()).noneMatch(EmailAddressUtil::isValid);
    }

    @Test
    void thePublicHintNamesOnlyTheFirstCharactersAndTheLastLabel() {
        assertThat(EmailAddressUtil.publicHint(" Player@Mail.Example.com ")).isEqualTo("p***@m***.com");
        assertThat(EmailAddressUtil.publicHint("a@b.de")).isEqualTo("a***@b***.de");
    }

    @Test
    void anAddressThatIsMissingOrInvalidHasNoPublicHint() {
        assertThat(EmailAddressUtil.publicHint(null)).isNull();
        assertThat(EmailAddressUtil.publicHint(" ")).isNull();
        assertThat(EmailAddressUtil.publicHint("not an address")).isNull();
    }

    @Test
    void aDomainOfOneLabelShowsNoLabel() {
        assertThat(EmailAddressUtil.publicHint("root@localhost")).isEqualTo("r***@l***");
    }
}
