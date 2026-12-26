package gg.modl.backend.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class MailPropertiesTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(MailPropertiesConfiguration.class);

    @Test
    void aHostWithoutASenderIsRefusedWithTheSettingsToChange() {
        assertThatThrownBy(() -> new MailProperties("smtp.example.com", 587, "mailer", "secret", null, true))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(MailProperties.SENDER_REQUIRED_MESSAGE)
            .hasMessageContaining("MODL_SMTP_FROM")
            .hasMessageContaining("MODL_SMTP_USERNAME");
    }

    @Test
    void anEmailUsernameIsTheSenderWhenNoFromIsSet() {
        MailProperties properties = new MailProperties("smtp.example.com", 587, "mailer@example.com", "secret", " ", true);

        assertThat(properties.configuration()).map(MailConfiguration::from).contains("mailer@example.com");
    }

    @Test
    void anExplicitFromWinsOverTheUsername() {
        MailProperties properties = new MailProperties("smtp.example.com", 587, "mailer@example.com", null, "noreply@example.com", true);

        assertThat(properties.configuration()).map(MailConfiguration::from).contains("noreply@example.com");
    }

    @Test
    void withoutAHostNothingIsConfiguredAndNoSenderIsNeeded() {
        assertThat(new MailProperties(null, null, "mailer", null, null, null).configuration()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 65_536})
    void aPortOutsideTheRangeIsRefusedNamingTheSetting(int port) {
        assertThatThrownBy(() -> new MailProperties("smtp.example.com", port, null, null, "noreply@example.com", true))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("MODL_SMTP_PORT (embedded.smtp.port) must be between 1 and 65535");
        assertThatThrownBy(() -> new MailProperties(null, port, null, null, null, null))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyAMissingPortMeansTheDefault() {
        MailProperties properties = new MailProperties("smtp.example.com", null, null, null, "noreply@example.com", true);

        assertThat(properties.configuration()).map(MailConfiguration::port).contains(MailProperties.DEFAULT_PORT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"modl <noreply@example.com>", "noreply", "a b@example.com"})
    void aSenderThatIsNoPlainAddressIsRefusedNamingTheSetting(String from) {
        assertThatThrownBy(() -> new MailProperties("smtp.example.com", 587, "mailer@example.com", null, from, true))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("MODL_SMTP_FROM (embedded.smtp.from) must be an email address, such as modl@example.com");
    }

    @Test
    void aHostThatIsNoHostIsRefusedNamingTheSetting() {
        assertThatThrownBy(() -> new MailProperties("smtp://smtp.example.com", 587, null, null, "noreply@example.com", true))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("MODL_SMTP_HOST (embedded.smtp.host)");
    }

    @Test
    void aBracketedIpv6HostIsUsedWithoutItsBrackets() {
        MailProperties properties = new MailProperties("[::1]", 25, null, null, "noreply@example.com", true);

        assertThat(properties.configuration()).map(MailConfiguration::host).contains("::1");
    }

    @Test
    void aHostWithoutASenderFailsPropertyBindingSoTheStartPrintsTheReason() {
        runner.withPropertyValues("modl.mail.host=smtp.mail.invalid", "modl.mail.username=mailer", "modl.mail.password=hunter2")
            .run(context -> {
                Throwable failure = context.getStartupFailure();
                assertThat(failure).isNotNull();
                assertThat(causes(failure)).anyMatch(BindException.class::isInstance);
                assertThat(failure).hasRootCauseInstanceOf(IllegalArgumentException.class)
                    .hasRootCauseMessage(MailProperties.SENDER_REQUIRED_MESSAGE);
                assertThat(causes(failure)).noneMatch(cause -> String.valueOf(cause.getMessage()).contains("hunter2"));
            });
    }

    @Test
    void aCompleteSmtpSettingBindsAndBecomesTheConfiguredDelivery() {
        runner.withPropertyValues("modl.mail.host=smtp.example.com", "modl.mail.username=mailer@example.com")
            .run(context -> assertThat(context.getBean(MailProperties.class).configuration())
                .map(MailConfiguration::from).contains("mailer@example.com"));
    }

    private static Stream<Throwable> causes(Throwable failure) {
        return Stream.iterate(failure, cause -> cause != null, Throwable::getCause);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(MailProperties.class)
    static class MailPropertiesConfiguration {
    }
}
