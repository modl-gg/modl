package gg.modl.backend.hostedimport.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.hostedimport.HostedArchiveFixture;
import gg.modl.backend.hostedimport.ImportTestContexts;
import gg.modl.backend.hostedimport.archive.ArchiveDocument;
import gg.modl.backend.hostedimport.archive.ExtendedJsonDecoder;
import gg.modl.backend.hostedimport.model.IssueCode;
import gg.modl.backend.hostedimport.model.IssueEntry;
import gg.modl.backend.player.notification.PlayerNotification;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlayerNotificationMappingTest {
    private static final String UUID = "0b7e8a3c-6c55-4b3a-9d8a-333333333333";
    private static final String RECENT = "{\"$numberLong\":\"" + ImportTestContexts.NOW.minusSeconds(60).toEpochMilli() + "\"}";

    @TempDir
    Path directory;

    private ImportContext context;

    @Test
    void aTypedNotificationKeepsItsTypeMessageAndData() throws IOException {
        List<PlayerNotification> notifications = notifications(
            "{\"id\":\"n1\",\"type\":\"TICKET_REPLY\",\"message\":\"Staff replied\",\"timestamp\":" + RECENT
                + ",\"data\":{\"ticketId\":\"T-1\"}}");

        assertThat(notifications).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo("TICKET_REPLY");
            assertThat(notification.message()).isEqualTo("Staff replied");
            assertThat(notification.data()).isEqualTo(Map.of("ticketId", "T-1"));
            assertThat(notification.createdAt()).isEqualTo(Instant.ofEpochMilli(ImportTestContexts.NOW.minusSeconds(60).toEpochMilli()));
        });
        assertThat(issues()).isEmpty();
    }

    @Test
    void invalidFieldsGetTheirDefaultsAndUnknownFieldsAreDroppedAndReported() throws IOException {
        List<PlayerNotification> notifications = notifications(
            "{\"id\":\"n1\",\"message\":\"Hello\",\"timestamp\":" + RECENT + ",\"data\":\"text\",\"priority\":3}",
            "{\"id\":\"n2\",\"type\":\"" + "x".repeat(65) + "\",\"message\":\"Long\",\"timestamp\":" + RECENT + "}");

        assertThat(notifications).extracting(PlayerNotification::type)
            .containsExactly(PlayerNotification.GENERIC_TYPE, PlayerNotification.GENERIC_TYPE);
        assertThat(notifications).extracting(PlayerNotification::data).containsOnly(Map.of());
        assertThat(issues()).containsOnlyKeys(IssueCode.VALUE_DEFAULTED);
        assertThat(issues().get(IssueCode.VALUE_DEFAULTED).samples())
            .containsExactlyInAnyOrder("notification.type", "notification.data", "notification.priority");
    }

    @Test
    void aNotificationWithoutAMessageIsRejectedAsInvalidNotExpired() throws IOException {
        List<PlayerNotification> notifications = notifications(
            "{\"id\":\"n1\",\"type\":\"TICKET_REPLY\",\"timestamp\":" + RECENT + "}",
            "{\"id\":\"n2\",\"type\":\"TICKET_REPLY\",\"message\":\"  \",\"timestamp\":" + RECENT + "}");

        assertThat(notifications).isEmpty();
        assertThat(issues()).containsOnlyKeys(IssueCode.RECORD_REJECTED);
        assertThat(issues().get(IssueCode.RECORD_REJECTED).count()).isEqualTo(2);
    }

    private List<PlayerNotification> notifications(String... notifications) throws IOException {
        context = ImportTestContexts.context(ImportTestContexts.index(new HostedArchiveFixture(), directory));
        return new PlayerMapper(context)
            .map(document("{\"_id\":\"p\",\"minecraftUuid\":\"" + UUID + "\",\"data\":{\"pendingNotifications\":["
                + String.join(",", notifications) + "]}}"))
            .orElseThrow()
            .notifications();
    }

    private Map<IssueCode, IssueEntry> issues() {
        return context.issues().tally().issues();
    }

    private static ArchiveDocument document(String json) {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        return ArchiveDocument.of(ExtendedJsonDecoder.decodeLine(bytes, bytes.length));
    }
}
