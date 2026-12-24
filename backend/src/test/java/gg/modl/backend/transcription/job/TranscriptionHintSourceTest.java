package gg.modl.backend.transcription.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiScopeResolver;
import gg.modl.backend.ai.http.AiScopeResolvers;
import gg.modl.backend.livemoderation.rules.LiveRuleCompiler;
import gg.modl.backend.livemoderation.rules.LiveRuleTester;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument;
import gg.modl.backend.transcription.TranscriptionFixtures;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.settings.TranscriptionSettings;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TranscriptionHintSourceTest {
    private static final TranscriptionConnection CONNECTION = new TranscriptionConnection(
        TranscriptionFixtures.CATALOG.find("speaches").orElseThrow(), URI.create("http://speech.example.test/v1"), null, "whisper", List.of());

    private final TranscriptionSettingsService settings = mock(TranscriptionSettingsService.class);
    private final LiveRuleTester rules = mock(LiveRuleTester.class);

    @BeforeEach
    void setUp() {
        when(settings.settings()).thenReturn(TranscriptionSettings.EMPTY.withHintTerms(List.of("creeper")));
        when(rules.current()).thenReturn(new LiveRuleCompiler().compiled(LiveRuleDocument.DEFAULTS));
    }

    @Test
    void aLocalProviderHearsTheNamesOfTheSpeakersAndTheServer() {
        AiScopeResolver local = AiScopeResolvers.resolving(new AiConnectScopes(), InetAddress.getLoopbackAddress());

        assertThat(hints(local)).containsExactly("Steve", "Survival", "creeper");
    }

    @Test
    void aPublicOrUnknownProviderHearsOnlyTheVocabulary() throws UnknownHostException {
        AiScopeResolver remote = AiScopeResolvers.resolving(new AiConnectScopes(), InetAddress.getByAddress(new byte[] {1, 1, 1, 1}));

        assertThat(hints(remote)).containsExactly("creeper");
        assertThat(hints(AiScopeResolvers.offline(new AiConnectScopes()))).containsExactly("creeper");
    }

    private List<String> hints(AiScopeResolver scopes) {
        return new TranscriptionHintSource(settings, rules, scopes, Clock.fixed(Instant.parse("2026-06-15T14:00:00Z"), ZoneOffset.UTC))
            .hints(CONNECTION, List.of("Steve"), "Survival");
    }
}
