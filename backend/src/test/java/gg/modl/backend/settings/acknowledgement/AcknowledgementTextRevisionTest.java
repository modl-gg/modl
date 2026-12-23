package gg.modl.backend.settings.acknowledgement;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AcknowledgementTextRevisionTest {
    private static final String FIXTURE = "golden/acknowledgement-texts.txt";

    @Test
    void everyKindIsPinnedAtItsCurrentRevision() throws IOException {
        Map<AcknowledgementKind, Integer> pinned = new EnumMap<>(AcknowledgementKind.class);
        for (String line : fixture().split("\n")) {
            String[] fields = line.split(" ");
            AcknowledgementKind kind = AcknowledgementKind.valueOf(fields[0]);
            assertThat(pinned.put(kind, Integer.parseInt(fields[1]))).as(kind.name()).isNull();
        }

        assertThat(pinned.keySet()).containsExactlyInAnyOrder(AcknowledgementKind.values());
        Arrays.stream(AcknowledgementKind.values())
            .forEach(kind -> assertThat(pinned.get(kind)).as(kind.name()).isEqualTo(kind.textRevision()));
    }

    private static String fixture() throws IOException {
        try (InputStream input = AcknowledgementTextRevisionTest.class.getClassLoader().getResourceAsStream(FIXTURE)) {
            assertThat(input).isNotNull();
            return new String(input.readAllBytes(), StandardCharsets.UTF_8).strip();
        }
    }
}
