package gg.modl.backend.api.minecraft;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@HttpIntegrationTest
class MinecraftMediaConfirmApiTest {
    private static final String CONFIRM_REPLAY = "/v1/minecraft/replays/confirm/";
    private static final String FORM = "application/x-www-form-urlencoded";

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @ParameterizedTest
    @CsvSource({
        "/v1/minecraft/replays/confirm/%s, REPLAY_NOT_FOUND",
        "/v3/minecraft/voice-clips/%s/confirm, VOICE_CLIP_NOT_FOUND"
    })
    void anEmptyPostFromAJavaPluginReachesItsRoute(String route, String missing) throws Exception {
        HttpURLConnection confirm = api.minecraftPostFromJava8(route.formatted(UUID.randomUUID()));
        send(confirm, "");

        assertThat(confirm.getResponseCode()).isEqualTo(404);
        assertThat(answer(confirm)).contains(missing);
    }

    @ParameterizedTest
    @ValueSource(strings = {FORM, "multipart/form-data; boundary=x"})
    void aFormWithABodyIsRefused(String contentType) throws Exception {
        HttpURLConnection form = api.minecraftPostFromJava8(CONFIRM_REPLAY + UUID.randomUUID());
        form.setRequestProperty("Content-Type", contentType);
        send(form, "a=b");

        assertThat(form.getResponseCode()).isEqualTo(415);
    }

    @Test
    void aFormInChunksIsRefusedOnlyWhenItHasABody() throws Exception {
        HttpURLConnection form = api.minecraftPostFromJava8(CONFIRM_REPLAY + UUID.randomUUID());
        form.setChunkedStreamingMode(0);
        send(form, "a=b");
        HttpURLConnection empty = api.minecraftPostFromJava8(CONFIRM_REPLAY + UUID.randomUUID());
        empty.setChunkedStreamingMode(0);
        send(empty, "");

        assertThat(form.getResponseCode()).isEqualTo(415);
        assertThat(empty.getResponseCode()).isEqualTo(404);
    }

    private static void send(HttpURLConnection connection, String body) throws IOException {
        try (OutputStream output = connection.getOutputStream()) {
            output.write(body.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String answer(HttpURLConnection connection) throws IOException {
        try (InputStream body = connection.getErrorStream()) {
            return new String(body.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
