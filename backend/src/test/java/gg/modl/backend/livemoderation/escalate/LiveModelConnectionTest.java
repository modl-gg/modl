package gg.modl.backend.livemoderation.escalate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.CapabilityEnvironment;
import gg.modl.backend.ai.capability.RecordedScope;
import gg.modl.backend.ai.connection.AiConnectionService;
import gg.modl.backend.ai.connection.AiProviderSettings;
import gg.modl.backend.ai.connection.AiProviderSettings.StoredConnection;
import gg.modl.backend.ai.connection.AiSettingsStore;
import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiConnectionState;
import gg.modl.backend.ai.model.AiProviderDefinition;
import gg.modl.backend.ai.model.AiRequestShape;
import gg.modl.backend.ai.model.AiUsageLimits;
import gg.modl.backend.ai.provider.AiProviderCatalog;
import java.net.URI;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LiveModelConnectionTest {
    private static final AiProviderDefinition OPENAI = new AiProviderCatalog().find("openai").orElseThrow();
    private static final AiRequestShape NEGOTIATED = OPENAI.initialShape().withOutputMode(AiRequestShape.OutputMode.JSON_OBJECT);

    private final AiConnectionService connections = mock(AiConnectionService.class);
    private final AiSettingsStore store = mock(AiSettingsStore.class);
    private final LiveModelConnection live = new LiveModelConnection(connections, store);

    @Test
    void theNegotiatedShapeIsKeptOnlyForTheSameModel() {
        configured("report-model", "https://api.openai.com/v1");
        assertThat(live.ready().orElseThrow().shape()).isEqualTo(NEGOTIATED);

        configured("live-model", "https://api.openai.com/v1");
        assertThat(live.ready().orElseThrow().shape()).isNull();
    }

    @Test
    void withoutALiveModelNothingIsReady() {
        configured(null, "https://api.openai.com/v1");

        assertThat(live.ready()).isEmpty();
        assertThat(live.fingerprint()).isEmpty();
    }

    @Test
    void theFingerprintFollowsTheModelAndTheWholeAddress() {
        configured("live-model", "https://gateway.example/team-a/v1");
        String first = live.fingerprint();

        configured("live-model", "https://gateway.example/team-b/v1");
        assertThat(live.fingerprint()).isNotEqualTo(first);

        configured("other-model", "https://gateway.example/team-a/v1");
        assertThat(live.fingerprint()).isNotEqualTo(first);

        configured("live-model", "https://gateway.example/team-a/v1");
        assertThat(live.fingerprint()).isEqualTo(first);
    }

    @Test
    void onlyALiveModelWhoseOwnAddressIsRecordedAsLocalStaysOnTheNetwork() {
        configured(null, "http://10.0.0.5:8000/v1");
        assertThat(live.sendsToPublicProvider()).isFalse();

        AiProviderSettings stored = configured("live-model", "http://10.0.0.5:8000/v1");
        assertThat(live.sendsToPublicProvider()).isTrue();

        when(store.current()).thenReturn(stored.withScope(OPENAI.id(), new RecordedScope("http://10.0.0.5:8000/v1", AiResolvedScope.LOCAL)));
        assertThat(live.sendsToPublicProvider()).isFalse();
        when(store.current()).thenReturn(stored.withScope(OPENAI.id(), new RecordedScope("http://10.0.0.5:8000/v1", AiResolvedScope.PUBLIC)));
        assertThat(live.sendsToPublicProvider()).isTrue();
        when(store.current()).thenReturn(stored.withScope(OPENAI.id(), new RecordedScope("http://10.0.0.6:8000/v1", AiResolvedScope.LOCAL)));
        assertThat(live.sendsToPublicProvider()).isTrue();
    }

    private AiProviderSettings configured(String liveModel, String baseUrl) {
        AiConnection report = new AiConnection(OPENAI, URI.create(baseUrl), "key", "report-model", NEGOTIATED);
        when(connections.state()).thenReturn(new AiConnectionState(AiConnectionState.Readiness.READY, OPENAI, Optional.of(report),
            CapabilityEnvironment.Managed.NONE, AiUsageLimits.DEFAULTS));
        AiProviderSettings stored = AiProviderSettings.EMPTY.withConnection(OPENAI.id(),
            new StoredConnection(baseUrl, "key", "report-model", null, null, null, liveModel, null));
        when(store.current()).thenReturn(stored);
        return stored;
    }
}
