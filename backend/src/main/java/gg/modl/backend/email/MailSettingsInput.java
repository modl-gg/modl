package gg.modl.backend.email;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.TextValues;
import org.jspecify.annotations.Nullable;

public record MailSettingsInput(String host, int port, @Nullable String username, String from, boolean starttls) {
    public MailSettingsInput {
        host = host == null ? "" : MailRules.withoutIpv6Brackets(host.trim());
        username = TextValues.trimmedOrNull(username);
        from = EmailAddressUtil.normalizeIfValid(from);
        if (!MailRules.isHost(host)) {
            throw new ValidationException("The SMTP host must be a host name or IP address");
        }
        if (!MailRules.isPort(port)) {
            throw new ValidationException("The SMTP port must be between 1 and 65535");
        }
        if (from == null) {
            throw new ValidationException("The sender address must be a valid email address");
        }
    }

    public MailConfiguration withPassword(@Nullable String password) {
        return new MailConfiguration(host, port, username, password, from, starttls);
    }
}
