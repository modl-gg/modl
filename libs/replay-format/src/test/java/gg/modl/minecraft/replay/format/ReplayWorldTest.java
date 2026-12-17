package gg.modl.minecraft.replay.format;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplayWorldTest {
    private static final String FIXTURE = "world-cost.txt";
    private static final List<String> COLUMNS = List.of("largest-state", "sky-light-bytes", "block-light-bytes", "biome-cells", "bytes");

    @Test
    void aDecodedSectionCostsWhatTheViewerChargesForIt() throws IOException {
        List<String> rows = rows();
        assertFalse(rows.isEmpty());
        for (String row : rows) {
            String[] words = row.split(" ");
            assertEquals(COLUMNS, IntStream.range(0, words.length).filter(index -> index % 2 == 0).mapToObj(index -> words[index]).toList(), row);
            long[] values = IntStream.range(0, words.length).filter(index -> index % 2 == 1).mapToLong(index -> Long.parseLong(words[index])).toArray();
            assertEquals(values[4], ReplayWorld.sectionBytes((int) values[0], (int) values[1], (int) values[2], (int) values[3]), row);
        }
    }

    @Test
    void aDimensionHoldsWholeSectionsUpToTheLimit() {
        assertTrue(ReplayWorld.isValidHeight(ReplayLimits.SECTION_BLOCKS_PER_AXIS));
        assertTrue(ReplayWorld.isValidHeight(ReplayLimits.MAX_DIMENSION_HEIGHT));
        assertFalse(ReplayWorld.isValidHeight(0));
        assertFalse(ReplayWorld.isValidHeight(ReplayLimits.SECTION_BLOCKS_PER_AXIS + 1));
        assertFalse(ReplayWorld.isValidHeight(ReplayLimits.MAX_DIMENSION_HEIGHT + ReplayLimits.SECTION_BLOCKS_PER_AXIS));
        assertFalse(ReplayWorld.isValidHeight(-ReplayLimits.SECTION_BLOCKS_PER_AXIS));
    }

    @Test
    void theLargestStateComparesStatesAsUnsigned() {
        assertEquals(7, ReplayWorld.largerState(3, 7));
        assertEquals(7, ReplayWorld.largerState(7, 3));
        assertEquals(-1, ReplayWorld.largerState(ReplayLimits.MAX_COMPACT_STATE, -1));
    }

    private static List<String> rows() throws IOException {
        try (InputStream file = ReplayWorldTest.class.getResourceAsStream(FIXTURE)) {
            assertNotNull(file, FIXTURE);
            return Arrays.asList(new String(file.readAllBytes(), StandardCharsets.UTF_8).split("\n"));
        }
    }
}
