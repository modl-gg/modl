package gg.modl.backend.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MailSettingsInputTest {
    private static final String SENDER = "noreply@example.com";

    @ParameterizedTest
    @CsvSource({
        "mail_relay, mail_relay",
        "' smtp.example.com ', smtp.example.com",
        "192.0.2.10, 192.0.2.10",
        "2001:db8::25, 2001:db8::25",
        "[::1], ::1"
    })
    void aHostNameOrAddressIsKeptInItsPlainForm(String given, String stored) {
        assertThat(new MailSettingsInput(given, 587, null, SENDER, true).host()).isEqualTo(stored);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a b", "smtp://smtp.example.com", "[smtp.example.com]", "[::1", "smtp.example.com:587"})
    void anythingElseIsRefusedAsAHost(String host) {
        assertThatThrownBy(() -> new MailSettingsInput(host, 587, null, SENDER, true))
            .isInstanceOf(ValidationException.class)
            .hasMessage("The SMTP host must be a host name or IP address");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 65_536})
    void aPortOutsideTheRangeIsRefused(int port) {
        assertThatThrownBy(() -> new MailSettingsInput("smtp.example.com", port, null, SENDER, true))
            .isInstanceOf(ValidationException.class)
            .hasMessage("The SMTP port must be between 1 and 65535");
    }

    @Test
    void aSenderThatIsNoAddressIsRefused() {
        assertThatThrownBy(() -> new MailSettingsInput("smtp.example.com", 587, null, "not an address", true))
            .isInstanceOf(ValidationException.class);
    }

    @Test
    void aBlankUserNameMeansNone() {
        assertThat(new MailSettingsInput("smtp.example.com", 587, " ", SENDER, true).username()).isNull();
    }
}
