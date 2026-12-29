package gg.modl.backend.punishment.type;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ProducesMutesGoldenTest {
    private static final String GOLDEN = "/golden/produces-mutes.txt";

    @Test
    void theBackendDecidesEveryCaseThePanelMirrorsTheSameWay() throws IOException {
        List<String> rows = golden();
        assertThat(rows).isNotEmpty();
        for (String row : rows) {
            String[] fields = row.split("\t");
            PunishmentType type = type(Boolean.parseBoolean(fields[0]), Integer.parseInt(fields[1]), fields[2]);
            assertThat(type.producesMutes()).as(row).isEqualTo(Boolean.parseBoolean(fields[3]));
        }
    }

    private static PunishmentType type(boolean customizable, int ordinal, String kinds) {
        PunishmentType.PunishmentTypeBuilder builder = PunishmentType.builder().customizable(customizable).ordinal(ordinal);
        if (kinds.equals("-")) {
            return builder.build();
        }
        DurationDetail[] details = Arrays.stream(kinds.split(",")).map(ProducesMutesGoldenTest::detail)
            .toArray(DurationDetail[]::new);
        return builder.singleSeverityPunishment(true)
            .singleSeverityDurations(new OffenseLevelDurations(details[0], details[1], details[2]))
            .build();
    }

    @Nullable
    private static DurationDetail detail(String kind) {
        return kind.equals("none") ? null : new DurationDetail(1, "days", kind);
    }

    private static List<String> golden() throws IOException {
        try (InputStream stream = Objects.requireNonNull(ProducesMutesGoldenTest.class.getResourceAsStream(GOLDEN))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().filter(line -> !line.isBlank()).toList();
        }
    }
}
