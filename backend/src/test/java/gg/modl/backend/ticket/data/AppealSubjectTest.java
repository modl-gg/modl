package gg.modl.backend.ticket.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AppealSubjectTest {

    @Test
    void readsThePunishmentAnAppealNames() {
        assertThat(AppealSubject.punishmentIdOf(Map.of("punishmentId", "ban-1"))).contains("ban-1");
        assertThat(AppealSubject.punishmentIdOf(Map.of("punishmentId", " "))).isEmpty();
        assertThat(AppealSubject.punishmentIdOf(Map.of("punishmentId", 42))).isEmpty();
    }

    @Test
    void writesBothKeys() {
        Map<String, Object> data = new HashMap<>();

        new AppealSubject("ban-1", "uuid").writeTo(data);

        assertThat(data).containsOnly(Map.entry("punishmentId", "ban-1"), Map.entry("playerUuid", "uuid"));
    }
}
