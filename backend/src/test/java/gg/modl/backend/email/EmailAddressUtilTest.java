package gg.modl.backend.email;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EmailAddressUtilTest {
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
