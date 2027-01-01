package gg.modl.backend.player.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class PlayerNotificationTypeTest {
    @Test
    void thePluginRendersExactlyTheseNotificationTypesAndShowsAnyOtherAsANotice() {
        assertThat(Arrays.stream(PlayerNotificationType.values()).map(Enum::name))
            .containsExactly("NOTICE", "PLAYER_WARNING", "MORE_WARNINGS", "TICKET_REPLY", "TICKET_CLOSED");
    }
}
