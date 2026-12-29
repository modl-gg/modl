package gg.modl.backend.transcription.settings;

import static gg.modl.backend.database.jooq.Tables.VOICE_TRANSCRIPTS;

import gg.modl.backend.ai.connection.AiCredentialRules;
import gg.modl.backend.ai.protocol.GeminiGenerateContentClient;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.transcription.provider.TranscriptionProtocol;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import java.util.List;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class TranscriptionCredentialRules {
    public static final String LANGUAGE_INVALID = "TRANSCRIPTION_LANGUAGE_INVALID";
    public static final int MAX_LANGUAGES = 4;
    public static final int MAX_MODEL_LENGTH = TextLimits.limit(VOICE_TRANSCRIPTS.MODEL);

    private static final Pattern MODEL_ID = Pattern.compile("[\\x21-\\x7E]{1," + MAX_MODEL_LENGTH + "}");
    private static final Pattern LANGUAGE = Pattern.compile("[a-z]{2,3}");

    private TranscriptionCredentialRules() {
    }

    public static boolean validKey(@Nullable String key) {
        return AiCredentialRules.validKey(key);
    }

    public static boolean validModel(TranscriptionProviderDefinition provider, @Nullable String model) {
        if (model == null || !MODEL_ID.matcher(model).matches()) {
            return false;
        }
        return provider.protocol() != TranscriptionProtocol.GEMINI_AUDIO || GeminiGenerateContentClient.pathModel(model).isPresent();
    }

    public static List<String> languages(List<String> languages) {
        List<String> distinct = languages.stream().map(String::trim).distinct().toList();
        if (distinct.size() > MAX_LANGUAGES || distinct.stream().anyMatch(language -> !LANGUAGE.matcher(language).matches())) {
            throw new ValidationException("Choose up to 4 language codes", LANGUAGE_INVALID);
        }
        return distinct;
    }
}
