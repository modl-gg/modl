package gg.modl.backend.email;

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

    public MailProperties {
        host = trimToNull(host);
        port = port == null || port <= 0 ? DEFAULT_PORT : port;
        username = trimToNull(username);
        password = password == null || password.isEmpty() ? null : password;
        from = trimToNull(from);
        starttls = starttls == null || starttls;
        requireSender(host, username, from);
    }

    public Optional<MailConfiguration> configuration() {
        Optional<String> sender = sender(username, from);
        if (host == null || sender.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new MailConfiguration(host, port, username, password, sender.get(), Boolean.TRUE.equals(starttls)));
    }

    private static void requireSender(@Nullable String host, @Nullable String username, @Nullable String from) {
        if (host != null && sender(username, from).isEmpty()) {
            throw new IllegalArgumentException(SENDER_REQUIRED_MESSAGE);
        }
    }

    private static Optional<String> sender(@Nullable String username, @Nullable String from) {
        return Optional.ofNullable(from).or(() -> Optional.ofNullable(username).filter(value -> value.contains("@")));
    }

    @Override
    public String toString() {
        return "MailProperties[host=" + host + ", port=" + port + ", username=" + username + ", from=" + from
            + ", starttls=" + starttls + "]";
    }

    @Nullable
    private static String trimToNull(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
