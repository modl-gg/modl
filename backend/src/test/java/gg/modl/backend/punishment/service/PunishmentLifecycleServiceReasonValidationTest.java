package gg.modl.backend.punishment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class PunishmentLifecycleServiceReasonValidationTest {
    private static final PunishmentIssuer STAFF_ISSUER = PunishmentIssuer.staff("Staff", null);

    private static final int BAN_ORDINAL = 2;

    private final LifecycleHarness harness = new LifecycleHarness();
    private final Server server = TestServers.server("server", "admin@example.com");

    @Test
    void rejectsReasonLongerThanLimit() {
        CreatePunishmentRequest request = requestWithReason(overlongReason(), null);

        ValidationException exception = assertThrows(ValidationException.class,
            () -> harness.issueFromPanel(server, STAFF_ISSUER, request));

        assertEquals("reason must be at most "
            + RequestValidationLimits.PLAYER_PUNISHMENT_REASON_MAX_LENGTH + " characters", exception.getMessage());
        verifyNoInteractions(harness.players);
    }

    @Test
    void rejectsDataReasonLongerThanLimit() {
        CreatePunishmentRequest request = requestWithReason(null, Map.of("reason", overlongReason()));

        assertThrows(ValidationException.class,
            () -> harness.issueFromPanel(server, STAFF_ISSUER, request));

        verifyNoInteractions(harness.players);
    }

    @Test
    void acceptsReasonAtLimit() {
        String reasonAtLimit = "r".repeat(RequestValidationLimits.PLAYER_PUNISHMENT_REASON_MAX_LENGTH);

        harness.issueFromPanel(server, STAFF_ISSUER, requestWithReason(reasonAtLimit, null));

        assertEquals(reasonAtLimit, harness.inserted().data().reason());
    }

    @Test
    void theLimitCountsAnEmojiAsOneCharacter() {
        String emojiAtLimit = "\uD83D\uDE00".repeat(RequestValidationLimits.PLAYER_PUNISHMENT_REASON_MAX_LENGTH);

        harness.issueFromPanel(server, STAFF_ISSUER, requestWithReason(emojiAtLimit, null));

        assertEquals(emojiAtLimit, harness.inserted().data().reason());
        assertThrows(ValidationException.class,
            () -> harness.issueFromPanel(server, STAFF_ISSUER, requestWithReason(emojiAtLimit + "!", null)));
    }

    @Test
    void rejectsMoreDataEntriesThanTheLimit() {
        Map<String, Object> data = IntStream.rangeClosed(0, RequestValidationLimits.PLAYER_PUNISHMENT_DATA_MAX_ENTRIES)
            .boxed()
            .collect(Collectors.toMap(entry -> "data-" + entry, entry -> "value"));

        ValidationException exception = assertThrows(ValidationException.class,
            () -> harness.issueFromPanel(server, STAFF_ISSUER, requestWithReason("Griefing", data)));

        assertEquals("data must contain no more than 50 entries", exception.getMessage());
        verifyNoInteractions(harness.players);
    }

    private String overlongReason() {
        return "r".repeat(RequestValidationLimits.PLAYER_PUNISHMENT_REASON_MAX_LENGTH + 1);
    }

    private CreatePunishmentRequest requestWithReason(String reason, Map<String, Object> data) {
        return new CreatePunishmentRequest(
            "Staff", null, PunishmentIssuerKind.STAFF, BAN_ORDINAL, null, null, null, null, null, data, reason, null);
    }
}
