package gg.modl.backend.player.service;

import gg.modl.backend.infrastructure.exception.ServiceUnavailableException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
@Slf4j
public class MojangApiService {
    static final int RESPONSE_LIMIT = 8 * 1024;
    static final String UNAVAILABLE_CODE = "MOJANG_UNAVAILABLE";
    static final Duration RETRY_AFTER = Duration.ofSeconds(30);

    private static final Pattern ACCOUNT_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final String PROFILE_BY_NAME_URL = "https://api.mojang.com/users/profiles/minecraft/";
    private static final String PROFILE_BY_UUID_URL = "https://sessionserver.mojang.com/session/minecraft/profile/";

    private final HttpClient httpClient;

    public MojangApiService() {
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    }

    public Optional<MojangProfile> lookupByUsername(String username) {
        if (!ACCOUNT_NAME.matcher(username).matches()) {
            return Optional.empty();
        }
        return fetchProfile(URI.create(PROFILE_BY_NAME_URL + username));
    }

    public Optional<MojangProfile> lookupByUuid(String uuid) {
        return UuidUtils.parse(uuid)
            .flatMap(id -> fetchProfile(URI.create(PROFILE_BY_UUID_URL + id.toString().replace("-", ""))));
    }

    private Optional<MojangProfile> fetchProfile(URI uri) {
        HttpRequest request = HttpRequest.newBuilder()
            .uri(uri)
            .timeout(Duration.ofSeconds(5))
            .GET()
            .build();
        try {
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                return profileOf(response.statusCode(), readBody(body));
            }
        } catch (IOException e) {
            throw unavailable(e.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable("interrupted");
        }
    }

    static Optional<MojangProfile> profileOf(int status, @Nullable String body) {
        return switch (status) {
            case 200 -> Optional.of(parseProfile(body)
                .orElseThrow(() -> unavailable("HTTP 200 without a readable profile")));
            case 204, 404 -> Optional.empty();
            default -> throw unavailable("HTTP " + status);
        };
    }

    private static ServiceUnavailableException unavailable(String cause) {
        log.warn("Mojang did not answer a profile lookup: {}", cause);
        return new ServiceUnavailableException("Mojang did not answer, try again in a moment", UNAVAILABLE_CODE, RETRY_AFTER);
    }

    static @Nullable String readBody(InputStream body) throws IOException {
        byte[] bytes = body.readNBytes(RESPONSE_LIMIT + 1);
        return bytes.length > RESPONSE_LIMIT ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    private static Optional<MojangProfile> parseProfile(@Nullable String json) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        JsonNode root;
        try {
            root = JsonMapper.shared().readTree(json);
        } catch (JacksonException e) {
            return Optional.empty();
        }

        JsonNode name = root.get("name");
        JsonNode id = root.get("id");
        if (name == null || !name.isString() || id == null || !id.isString()) {
            return Optional.empty();
        }
        return UuidUtils.parse(id.asString()).map(uuid -> new MojangProfile(name.asString(), uuid));
    }

    public record MojangProfile(String name, UUID uuid) {}
}
