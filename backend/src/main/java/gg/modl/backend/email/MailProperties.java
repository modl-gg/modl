package gg.modl.backend.email;

import gg.modl.backend.infrastructure.util.TextValues;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "modl.mail")
public record MailProperties(
    @Nullable String host,
    Integer port,
    @Nullable String username,
    @Nullable String password,
    @Nullable String from,
    @Nullable Boolean starttls
) {
    public static final int DEFAULT_PORT = 587;
    static final String SENDER_REQUIRED_MESSAGE =
        "MODL_SMTP_FROM must be set when MODL_SMTP_HOST is set, unless MODL_SMTP_USERNAME is an email address";
    static final String HOST_MESSAGE = "MODL_SMTP_HOST (embedded.smtp.host) must be a host name or IP address, such as smtp.example.com";
    static final String PORT_MESSAGE = "MODL_SMTP_PORT (embedded.smtp.port) must be between 1 and 65535";
    static final String SENDER_MESSAGE = "MODL_SMTP_FROM (embedded.smtp.from) must be an email address, such as modl@example.com";

    public MailProperties {
        host = TextValues.trimmedOrNull(host);
        host = host == null ? null : MailRules.withoutIpv6Brackets(host);
        port = port == null ? DEFAULT_PORT : port;
        username = TextValues.trimmedOrNull(username);
        password = password == null || password.isEmpty() ? null : password;
        from = TextValues.trimmedOrNull(from);
        starttls = starttls == null || starttls;
        require(MailRules.isPort(port), PORT_MESSAGE);
        if (host != null) {
            require(MailRules.isHost(host), HOST_MESSAGE);
            require(from == null || MailRules.isSender(from), SENDER_MESSAGE);
            require(sender(username, from).isPresent(), SENDER_REQUIRED_MESSAGE);
        }
    }

    public Optional<MailConfiguration> configuration() {
        Optional<String> sender = sender(username, from);
        if (host == null || sender.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new MailConfiguration(host, port, username, password, sender.get(), Boolean.TRUE.equals(starttls)));
    }

    private static void require(boolean met, String message) {
        if (!met) {
            throw new IllegalArgumentException(message);
        }
    }

    private static Optional<String> sender(@Nullable String username, @Nullable String from) {
        return Optional.ofNullable(from).or(() -> Optional.ofNullable(username).filter(MailRules::isSender));
    }

    @Override
    public String toString() {
        return "MailProperties[host=" + host + ", port=" + port + ", username=" + username + ", from=" + from
            + ", starttls=" + starttls + "]";
    }
}
