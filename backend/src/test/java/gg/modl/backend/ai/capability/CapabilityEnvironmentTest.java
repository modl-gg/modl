package gg.modl.backend.ai.capability;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class CapabilityEnvironmentTest {
    @Test
    void aKeyAloneLocksTheKeyAndTheBaseUrlButNamesNoProvider() {
        CapabilityEnvironment environment = new CapabilityEnvironment(null, "secret", null, null);

        assertThat(environment.managed()).isEqualTo(new CapabilityEnvironment.Managed(false, true, false, true));
        assertThat(environment.managed().any()).isTrue();
    }

    @Test
    void aModelAloneLocksOnlyTheModel() {
        CapabilityEnvironment environment = new CapabilityEnvironment(null, null, "whisper-1", null);

        assertThat(environment.managed()).isEqualTo(new CapabilityEnvironment.Managed(false, false, true, false));
        assertThat(environment.anySet()).isTrue();
    }

    @Test
    void blankValuesAreUnset() {
        assertThat(new CapabilityEnvironment(" ", "", null, "  ").anySet()).isFalse();
    }

    @Test
    void eachCapabilityReadsItsOwnVariables() {
        MockEnvironment environment = new MockEnvironment()
            .withProperty("modl.transcription.provider", "groq")
            .withProperty("modl.transcription.api-key", "gsk-1")
            .withProperty("modl.screening.kind", "moderation-api")
            .withProperty("modl.screening.base-url", "https://moderation.example/v1");
        CapabilityEnvironmentReader reader = new CapabilityEnvironmentReader(environment);

        assertThat(reader.read(AiCapability.TRANSCRIPTION)).isEqualTo(new CapabilityEnvironment("groq", "gsk-1", null, null));
        assertThat(reader.read(AiCapability.SCREENING))
            .isEqualTo(new CapabilityEnvironment("moderation-api", null, null, "https://moderation.example/v1"));
    }

    @Test
    void theTextFormNeverCarriesTheKey() {
        assertThat(new CapabilityEnvironment("groq", "gsk-very-secret", null, null).toString()).doesNotContain("gsk-very-secret");
    }
}
