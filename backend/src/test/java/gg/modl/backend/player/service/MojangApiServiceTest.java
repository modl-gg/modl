package gg.modl.backend.player.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import gg.modl.backend.infrastructure.exception.ServiceUnavailableException;
import gg.modl.backend.player.service.MojangApiService.MojangProfile;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class MojangApiServiceTest {
    private static final UUID JEB = UUID.fromString("853c80ef-3c37-49fd-aa49-938b674adae6");
    private static final String JEB_JSON = "{\"id\":\"853c80ef3c3749fdaa49938b674adae6\",\"name\":\"jeb_\"}";

    @Test
    void aProfileWithADashlessIdIsFound() {
        assertEquals(Optional.of(new MojangProfile("jeb_", JEB)), MojangApiService.profileOf(200, JEB_JSON));
    }

    @Test
    void aProfileWithADashedIdIsFound() {
        assertEquals(Optional.of(new MojangProfile("jeb_", JEB)),
            MojangApiService.profileOf(200, "{\"id\":\"853c80ef-3c37-49fd-aa49-938b674adae6\",\"name\":\"jeb_\"}"));
    }

    @Test
    void theNameIsTheTopLevelOneAndNotThatOfAProperty() {
        String json = "{\"id\":\"853c80ef3c3749fdaa49938b674adae6\",\"name\":\"Notch\","
            + "\"properties\":[{\"name\":\"textures\",\"value\":\"eyJ0ZXh0dXJlcyI6e319\"}]}";

        assertEquals(Optional.of(new MojangProfile("Notch", JEB)), MojangApiService.profileOf(200, json));
    }

    @ParameterizedTest
    @ValueSource(ints = {204, 404})
    void aPlayerMojangDoesNotKnowIsNotFound(int status) {
        assertEquals(Optional.empty(), MojangApiService.profileOf(status, ""));
    }

    @ParameterizedTest
    @ValueSource(ints = {301, 403, 429, 500, 503})
    void anyOtherStatusMeansMojangDidNotAnswer(int status) {
        assertUnavailable(status, JEB_JSON);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "  ",
        "not json",
        "[]",
        "{\"id\":\"853c80ef3c3749fdaa49938b674adae6\"}",
        "{\"name\":\"jeb_\"}",
        "{\"id\":\"not-a-uuid\",\"name\":\"jeb_\"}",
        "{\"id\":\"853c80ef3c3749fdaa49938b674adae\",\"name\":\"jeb_\"}"
    })
    void anUnreadableProfileMeansMojangDidNotAnswer(@Nullable String body) {
        assertUnavailable(200, body);
    }

    @Test
    void namesAndIdsMojangCannotHaveAreNotFoundWithoutARequest() {
        MojangApiService service = new MojangApiService();

        assertEquals(Optional.empty(), service.lookupByUsername(".Bedrock"));
        assertEquals(Optional.empty(), service.lookupByUsername("seventeen_letters"));
        assertEquals(Optional.empty(), service.lookupByUuid("not-a-uuid"));
    }

    @Test
    void aBodyWithinTheLimitIsReadWhole() throws IOException {
        assertEquals(JEB_JSON, MojangApiService.readBody(stream(JEB_JSON.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void aBodyOverTheLimitIsNotRead() throws IOException {
        byte[] oversized = new byte[MojangApiService.RESPONSE_LIMIT + 1];
        Arrays.fill(oversized, (byte) ' ');

        assertNull(MojangApiService.readBody(stream(oversized)));
    }

    private static void assertUnavailable(int status, @Nullable String body) {
        ServiceUnavailableException thrown =
            assertThrows(ServiceUnavailableException.class, () -> MojangApiService.profileOf(status, body));

        assertEquals("MOJANG_UNAVAILABLE", thrown.getMachineCode());
        assertEquals(Optional.of(Duration.ofSeconds(30)), thrown.retryAfter());
    }

    private static InputStream stream(byte[] bytes) {
        return new ByteArrayInputStream(bytes);
    }
}
