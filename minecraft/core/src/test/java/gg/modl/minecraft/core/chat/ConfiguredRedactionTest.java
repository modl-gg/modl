package gg.modl.minecraft.core.chat;

import gg.modl.redaction.CredentialCommandRedactor;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConfiguredRedactionTest {
    @Test
    void configuredAliasesOfModlSecretsAreRedacted() {
        CredentialCommandRedactor aliased = ConfiguredRedaction.redactor(
                Collections.singletonMap("modl", "mod|panel"), Collections.emptyList(), Collections::singleton);
        CredentialCommandRedactor claimAliased = ConfiguredRedaction.redactor(
                Collections.singletonMap("tclaim", "mine| "), Collections.emptyList(), Collections::singleton);

        assertEquals("/panel link [REDACTED]", aliased.redact("/panel link ABCD-1234"));
        assertEquals("/mod link [REDACTED]", aliased.redact("/mod link ABCD-1234"));
        assertEquals("/modl link [REDACTED]", aliased.redact("/modl link ABCD-1234"));
        assertEquals("/mine [REDACTED]", claimAliased.redact("/mine TICKET-1 access-key"));
        assertEquals("/mine TICKET-1", aliased.redact("/mine TICKET-1"));
    }

    @Test
    void configuredCommandsExtendTheBuiltInList() {
        CredentialCommandRedactor configured = ConfiguredRedaction.redactor(Collections.emptyMap(),
                Arrays.asList("/MyAuth:Vault", "bank setpin", " ", ""), Collections::singleton);

        assertEquals("/vault [REDACTED]", configured.redact("/vault 9876"));
        assertEquals("/bank setpin [REDACTED]", configured.redact("/bank setpin 1234"));
        assertEquals("/login [REDACTED]", configured.redact("/login hunter2"));
        assertEquals("/bank balance Steve", configured.redact("/bank balance Steve"));
    }

    @Test
    void platformAliasesOfCredentialCommandsAreRedacted() {
        CredentialCommandRedactor withAliases = ConfiguredRedaction.redactor(Collections.emptyMap(),
                Collections.emptyList(), label -> "lg".equals(label)
                        ? Arrays.asList("lg", "authme:login") : Collections.singleton(label));

        assertEquals("/lg [REDACTED]", withAliases.redact("/lg hunter2"));
        assertEquals("/tell Steve hello", withAliases.redact("/tell Steve hello"));
    }
}
