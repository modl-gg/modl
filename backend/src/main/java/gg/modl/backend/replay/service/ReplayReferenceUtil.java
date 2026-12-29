package gg.modl.backend.replay.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import org.jspecify.annotations.Nullable;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

public final class ReplayReferenceUtil {
    private static final String REPLAY_ID_QUERY_PARAM = "id";
    private static final Pattern WEB_SCHEME = Pattern.compile("https?", Pattern.CASE_INSENSITIVE);
    private static final String INVALID_UUID_MESSAGE = "Target UUID must be a valid UUID";

    private ReplayReferenceUtil() {
    }

    public static String requireValidUuid(String value) {
        return UuidUtils.parse(value).map(UUID::toString)
            .orElseThrow(() -> new ValidationException(INVALID_UUID_MESSAGE));
    }

    public static @Nullable String validUuidIfPresent(@Nullable String value) {
        return value == null || value.isBlank() ? null : requireValidUuid(value);
    }

    public static @Nullable String extractReplayId(@Nullable String replayReference) {
        String normalized = normalize(replayReference);
        if (normalized == null) {
            return null;
        }
        if (isRawReplayId(normalized)) {
            return normalized;
        }
        try {
            URI uri = new URI(normalized);
            String query = uri.getRawQuery();
            if (query == null || query.isBlank()) {
                return null;
            }
            for (String pair : query.split("&")) {
                int separator = pair.indexOf('=');
                String key = separator >= 0 ? pair.substring(0, separator) : pair;
                if (!REPLAY_ID_QUERY_PARAM.equals(URLDecoder.decode(key, StandardCharsets.UTF_8))) {
                    continue;
                }
                String value = separator >= 0 ? pair.substring(separator + 1) : "";
                return normalize(URLDecoder.decode(value, StandardCharsets.UTF_8));
            }
            return null;
        } catch (IllegalArgumentException | URISyntaxException exception) {
            return null;
        }
    }

    public static Optional<String> webLink(@Nullable String replayReference) {
        String normalized = normalize(replayReference);
        if (normalized == null) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(normalized);
            return isWebAddress(uri) ? Optional.of(normalized) : Optional.empty();
        } catch (URISyntaxException exception) {
            return Optional.empty();
        }
    }

    public static @Nullable String normalize(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static boolean isWebAddress(URI uri) {
        return uri.getScheme() != null && WEB_SCHEME.matcher(uri.getScheme()).matches() && uri.getRawAuthority() != null;
    }

    private static boolean isRawReplayId(String replayReference) {
        return !replayReference.contains("://")
               && !replayReference.contains("/")
               && !replayReference.contains("?")
               && !replayReference.contains("#");
    }
}
