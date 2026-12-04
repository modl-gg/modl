package gg.modl.backend.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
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
