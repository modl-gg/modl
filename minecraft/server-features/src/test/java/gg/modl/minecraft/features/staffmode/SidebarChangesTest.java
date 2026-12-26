package gg.modl.minecraft.features.staffmode;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SidebarChangesTest {

    @Test
    void theFirstRenderSetsEveryLineInOrder() {
        SidebarChanges changes = SidebarChanges.between(Collections.emptyMap(), board("date", "players", "staff"));

        assertEquals(Arrays.asList("date", "players", "staff"), new ArrayList<>(changes.getToSet().keySet()));
        assertEquals(board("date", "players", "staff"), changes.getToSet());
        assertTrue(changes.getToRemove().isEmpty());
    }

    @Test
    void aChangedLineReplacesOnlyItself() {
        SidebarChanges changes = SidebarChanges.between(board("date", "players 3", "staff"), board("date", "players 4", "staff"));

        assertEquals(Collections.singletonList("players 3"), changes.getToRemove());
        assertEquals(Collections.singletonMap("players 4", 2), changes.getToSet());
    }

    @Test
    void aShorterBoardMovesTheLinesItKeeps() {
        SidebarChanges changes = SidebarChanges.between(board("date", "players", "staff"), board("date", "players"));

        assertEquals(Collections.singletonList("staff"), changes.getToRemove());
        assertEquals(board("date", "players"), changes.getToSet());
    }

    @Test
    void theSameBoardChangesNothing() {
        SidebarChanges changes = SidebarChanges.between(board("date", "players"), board("date", "players"));

        assertTrue(changes.getToRemove().isEmpty());
        assertTrue(changes.getToSet().isEmpty());
    }

    private static Map<String, Integer> board(String... lines) {
        Map<String, Integer> scores = new LinkedHashMap<>();
        for (int index = 0; index < lines.length; index++) scores.put(lines[index], lines.length - index);
        return scores;
    }
}
