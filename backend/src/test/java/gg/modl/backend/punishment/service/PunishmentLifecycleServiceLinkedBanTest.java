package gg.modl.backend.punishment.service;

import static gg.modl.backend.punishment.service.LifecycleHarness.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.server.data.Server;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PunishmentLifecycleServiceLinkedBanTest {
    private static final PunishmentIssuer MOD = PunishmentIssuer.staff("Mod", null);
    private static final int MANUAL_BAN = 2;
    private static final String PARENT_ID = "PARENT01";

    private final Server server = mock(Server.class);
    private final LifecycleHarness harness = new LifecycleHarness();

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void aLinkedBanWithoutTheBanItLinksToIsRefusedBeforeAnythingIsRead(String linkedBanId) {
        Map<String, Object> data = new HashMap<>();
        data.put("linkedBanId", linkedBanId);

        assertThatThrownBy(() -> harness.issueFromPanel(server, MOD, request(Punishment.LINKED_BAN_TYPE_ORDINAL, data)))
            .isInstanceOf(ValidationException.class)
            .extracting(error -> ((ValidationException) error).getMachineCode())
            .isEqualTo("LINKED_BAN_PARENT_REQUIRED");

        assertThat(harness.inserted()).isNull();
        verifyNoInteractions(harness.players);
    }

    @Test
    void aLinkedBanWithoutAnyDataIsRefused() {
        assertThatThrownBy(() -> harness.issueFromPanel(server, MOD, request(Punishment.LINKED_BAN_TYPE_ORDINAL, null)))
            .isInstanceOf(ValidationException.class)
            .extracting(error -> ((ValidationException) error).getMachineCode())
            .isEqualTo("LINKED_BAN_PARENT_REQUIRED");
    }

    @Test
    void linkedBanIdMustBeTheBareIdOfAnExistingPunishment() {
        harness.store(parentBan());

        for (Object invalid : List.<Object>of(PARENT_ID + " - Steve", "UNKNOWN1", 7.0)) {
            assertThatThrownBy(() -> harness.issueFromPanel(server, MOD,
                request(Punishment.LINKED_BAN_TYPE_ORDINAL, Map.of("linkedBanId", invalid))))
                .isInstanceOf(ValidationException.class);
        }
        assertThat(harness.inserted()).isNull();
        harness.issueFromPanel(server, MOD, request(Punishment.LINKED_BAN_TYPE_ORDINAL, Map.of("linkedBanId", PARENT_ID)));

        assertThat(harness.inserted().getTypeOrdinal()).isEqualTo(Punishment.LINKED_BAN_TYPE_ORDINAL);
        assertThat(harness.inserted().data().linkedBanId()).isEqualTo(PARENT_ID);
        assertThat(harness.inserted().data().duration()).isNull();
    }

    @Test
    void aBlankLinkedBanIdMeansNoLink() {
        harness.issueFromPanel(server, MOD, request(MANUAL_BAN, Map.of("linkedBanId", " ")));

        assertThat(harness.inserted().data().linkedBanId()).isNull();
    }

    @Test
    void otherTypesNeedNoLinkedBan() {
        harness.issueFromPanel(server, MOD, request(MANUAL_BAN, null));

        assertThat(harness.inserted().data().linkedBanId()).isNull();
    }

    private static Punishment parentBan() {
        return new Punishment(PARENT_ID, MANUAL_BAN, "Mod", null, PunishmentIssuerKind.STAFF, NOW.minusSeconds(60), NOW.minusSeconds(60),
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new HashMap<>(Map.of("enforcementCategory", "BAN")));
    }

    private static CreatePunishmentRequest request(int ordinal, Map<String, Object> data) {
        return new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, ordinal, null, null, null, null, null, data, null, null);
    }
}
