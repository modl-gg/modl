package gg.modl.backend.player.service;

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
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
@Slf4j
public class MojangApiService {

    private static final Pattern ACCOUNT_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Pattern ACCOUNT_ID = Pattern.compile("[0-9a-fA-F]{32}");
    static final int RESPONSE_LIMIT = 8 * 1024;

    private final HttpClient httpClient;
    private static final String PROFILE_BY_NAME_URL = "https://api.mojang.com/users/profiles/minecraft/";
    private static final String PROFILE_BY_UUID_URL = "https://sessionserver.mojang.com/session/minecraft/profile/";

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
        String dashlessUuid = uuid.replace("-", "");
        if (!ACCOUNT_ID.matcher(dashlessUuid).matches()) {
            return Optional.empty();
        }
        return fetchProfile(URI.create(PROFILE_BY_UUID_URL + dashlessUuid));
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
                if (response.statusCode() != 200) {
                    return Optional.empty();
                }
                return readBody(body).flatMap(MojangApiService::parseProfile);
            }
        } catch (IOException e) {
            log.warn("Mojang API lookup {} failed: {}", uri, e.toString());
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    static Optional<String> readBody(InputStream body) throws IOException {
        byte[] bytes = body.readNBytes(RESPONSE_LIMIT + 1);
        if (bytes.length > RESPONSE_LIMIT) {
            return Optional.empty();
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        return text.isBlank() ? Optional.empty() : Optional.of(text);
    }

    static Optional<MojangProfile> parseProfile(String json) {
        JsonNode root;
        try {
            root = JsonMapper.shared().readTree(json);
        } catch (JacksonException e) {
            return Optional.empty();
        }

        JsonNode nameNode = root.get("name");
        JsonNode idNode = root.get("id");
        if (nameNode == null || !nameNode.isString() || idNode == null || !idNode.isString()) {
            return Optional.empty();
        }

        String dashlessId = idNode.asString().replace("-", "");
        if (!ACCOUNT_ID.matcher(dashlessId).matches()) {
            return Optional.empty();
        }
        return Optional.of(new MojangProfile(nameNode.asString(), fromDashlessUuid(dashlessId)));
    }

    private static UUID fromDashlessUuid(String id) {
        String withDashes = id.replaceFirst(
            "(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})",
            "$1-$2-$3-$4-$5"
        );
        return UUID.fromString(withDashes);
    }

    public record MojangProfile(String name, UUID uuid) {}
}
