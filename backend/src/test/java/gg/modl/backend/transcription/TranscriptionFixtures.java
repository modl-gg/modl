package gg.modl.backend.transcription;

import gg.modl.backend.ai.http.AiConnectScopes;
import gg.modl.backend.ai.http.AiProviderCallFactory;
import gg.modl.backend.ai.http.LocalAiServer;
import gg.modl.backend.ai.protocol.AiProviderCall;
import gg.modl.backend.transcription.protocol.DeepgramListenClient;
import gg.modl.backend.transcription.protocol.GeminiAudioTranscriptionClient;
import gg.modl.backend.transcription.protocol.OpenAiTranscriptionClient;
import gg.modl.backend.transcription.protocol.TranscriptionClients;
import gg.modl.backend.transcription.protocol.TranscriptionShapeMemory;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionProviderCatalog;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class TranscriptionFixtures {
    public static final TranscriptionProviderCatalog CATALOG = new TranscriptionProviderCatalog();

    private TranscriptionFixtures() {
    }

    public static TranscriptionClients clients(AiConnectScopes scopes) {
        AiProviderCall call = AiProviderCallFactory.local(scopes);
        return new TranscriptionClients(List.of(new OpenAiTranscriptionClient(call, new TranscriptionShapeMemory()),
            new DeepgramListenClient(call), new GeminiAudioTranscriptionClient(call)));
    }

    public static TranscriptionConnection connection(String provider, LocalAiServer server, @Nullable String key, String model,
                                                     List<String> languages) {
        return new TranscriptionConnection(CATALOG.find(provider).orElseThrow(), URI.create(server.baseUrl() + "/v1"), key, model,
            languages);
    }

    public static byte[] probeSample() {
        try (InputStream input = TranscriptionFixtures.class.getResourceAsStream("/gg/modl/backend/transcription/transcription-probe.opus")) {
            if (input == null) {
                throw new IllegalStateException("probe sample missing");
            }
            return input.readAllBytes();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
