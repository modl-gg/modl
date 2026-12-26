package gg.modl.backend.transcription.provider;

import gg.modl.backend.ai.capability.CapabilityCatalog;
import gg.modl.backend.ai.model.AiProviderDefinition.Group;
import gg.modl.backend.ai.model.AiProviderDefinition.KeyPolicy;
import gg.modl.backend.transcription.settings.TranscriptionCredentialRules;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class TranscriptionProviderCatalog implements CapabilityCatalog<TranscriptionProviderDefinition> {
    public static final String CUSTOM = "custom";

    private static final TranscriptionCapabilities WHISPER_WITH_PROBABILITY = new TranscriptionCapabilities(true, true, false, false);
    private static final TranscriptionCapabilities SEGMENTS_ONLY = new TranscriptionCapabilities(true, false, false, false);
    private static final TranscriptionCapabilities TEXT_ONLY = new TranscriptionCapabilities(false, false, false, false);
    private static final TranscriptionLimitsOfProvider CLOUD_UPLOAD =
        new TranscriptionLimitsOfProvider(25 * TranscriptionLimitsOfProvider.MEGABYTE, 1800, 1);
    private static final TranscriptionLimitsOfProvider LOCAL_UPLOAD =
        new TranscriptionLimitsOfProvider(100 * TranscriptionLimitsOfProvider.MEGABYTE, 3600, 0);

    private final List<TranscriptionProviderDefinition> providers = List.of(
        cloud("openai", "OpenAI", TranscriptionProtocol.OPENAI_TRANSCRIPTIONS, "https://api.openai.com/v1",
            "https://platform.openai.com/api-keys", WHISPER_WITH_PROBABILITY, TranscriptionResponseShape.VERBOSE_JSON_SEGMENTS,
            TranscriptionHintSupport.PROMPT_224_TOKENS, CLOUD_UPLOAD, true),
        cloud("groq", "Groq", TranscriptionProtocol.OPENAI_TRANSCRIPTIONS, "https://api.groq.com/openai/v1",
            "https://console.groq.com/keys", WHISPER_WITH_PROBABILITY, TranscriptionResponseShape.VERBOSE_JSON_SEGMENTS,
            TranscriptionHintSupport.PROMPT_224_TOKENS, new TranscriptionLimitsOfProvider(25 * TranscriptionLimitsOfProvider.MEGABYTE,
                1800, 10), true),
        cloud("mistral", "Mistral", TranscriptionProtocol.OPENAI_TRANSCRIPTIONS, "https://api.mistral.ai/v1",
            "https://console.mistral.ai/api-keys", new TranscriptionCapabilities(true, false, false, true),
            TranscriptionResponseShape.JSON_SEGMENTS, TranscriptionHintSupport.NONE, CLOUD_UPLOAD, true),
        cloud("deepgram", "Deepgram", TranscriptionProtocol.DEEPGRAM_LISTEN, "https://api.deepgram.com/v1",
            "https://console.deepgram.com/", SEGMENTS_ONLY, TranscriptionResponseShape.DEEPGRAM_UTTERANCES,
            TranscriptionHintSupport.KEYTERM, new TranscriptionLimitsOfProvider(100 * TranscriptionLimitsOfProvider.MEGABYTE, 3600, 1),
            false),
        cloud("gemini", "Gemini", TranscriptionProtocol.GEMINI_AUDIO, "https://generativelanguage.googleapis.com/v1beta",
            "https://aistudio.google.com/apikey", new TranscriptionCapabilities(true, false, true, true),
            TranscriptionResponseShape.GEMINI_JSON, TranscriptionHintSupport.NONE,
            new TranscriptionLimitsOfProvider(18 * TranscriptionLimitsOfProvider.MEGABYTE, 1800, 1), false),
        local("speaches", "Speaches", "http://localhost:8000/v1", WHISPER_WITH_PROBABILITY, TranscriptionInput.OGG_OPUS,
            TranscriptionResponseShape.VERBOSE_JSON_SEGMENTS, TranscriptionHintSupport.PROMPT_224_TOKENS, true),
        local("ollama", "Ollama", "http://localhost:11434/v1", new TranscriptionCapabilities(false, false, true, false),
            TranscriptionInput.WAV_ONLY, TranscriptionResponseShape.JSON_TEXT, TranscriptionHintSupport.NONE, true),
        local("whisper-cpp", "whisper.cpp", "http://localhost:8080/v1", SEGMENTS_ONLY, TranscriptionInput.WAV_ONLY,
            TranscriptionResponseShape.VERBOSE_JSON_SEGMENTS, TranscriptionHintSupport.PROMPT_224_TOKENS, false),
        local("vllm", "vLLM", "http://localhost:8000/v1", TEXT_ONLY, TranscriptionInput.OGG_OPUS,
            TranscriptionResponseShape.JSON_TEXT, TranscriptionHintSupport.PROMPT_224_TOKENS, true),
        local("localai", "LocalAI", "http://localhost:8080/v1", TEXT_ONLY, TranscriptionInput.OGG_OPUS,
            TranscriptionResponseShape.JSON_TEXT, TranscriptionHintSupport.PROMPT_224_TOKENS, true),
        new TranscriptionProviderDefinition(CUSTOM, "Custom (OpenAI-compatible)", Group.CUSTOM,
            TranscriptionProtocol.OPENAI_TRANSCRIPTIONS, null, true, KeyPolicy.OPTIONAL, null, TEXT_ONLY, TranscriptionInput.OGG_OPUS,
            TranscriptionResponseShape.JSON_TEXT, TranscriptionHintSupport.NONE, LOCAL_UPLOAD, true));

    @Override
    public List<TranscriptionProviderDefinition> all() {
        return providers;
    }

    @Override
    public Optional<TranscriptionProviderDefinition> find(@Nullable String id) {
        if (id == null) {
            return Optional.empty();
        }
        return providers.stream().filter(provider -> provider.id().equals(id)).findFirst();
    }

    private static TranscriptionProviderDefinition cloud(String id, String name, TranscriptionProtocol protocol, String baseUrl,
                                                         String keyPage, TranscriptionCapabilities capabilities,
                                                         TranscriptionResponseShape shape, TranscriptionHintSupport hints,
                                                         TranscriptionLimitsOfProvider limits, boolean listsModels) {
        return new TranscriptionProviderDefinition(id, name, Group.CLOUD, protocol, URI.create(baseUrl), false, KeyPolicy.REQUIRED,
            URI.create(keyPage), capabilities, TranscriptionInput.OGG_OPUS, shape, hints, limits, listsModels);
    }

    private static TranscriptionProviderDefinition local(String id, String name, String baseUrl, TranscriptionCapabilities capabilities,
                                                         TranscriptionInput input, TranscriptionResponseShape shape,
                                                         TranscriptionHintSupport hints, boolean listsModels) {
        return new TranscriptionProviderDefinition(id, name, Group.LOCAL, TranscriptionProtocol.OPENAI_TRANSCRIPTIONS,
            URI.create(baseUrl), true, KeyPolicy.OPTIONAL, null, capabilities, input, shape, hints, LOCAL_UPLOAD, listsModels);
    }

    @Override
    public boolean acceptsModel(TranscriptionProviderDefinition provider, String model) {
        return TranscriptionCredentialRules.validModel(provider, model);
    }
}
