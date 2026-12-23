package gg.modl.voice.recording;

import gg.modl.voice.format.TimeSpan;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class IntervalsTest {
    @Test
    void containmentInSortedSpansMatchesAWalkOverEverySpan() {
        List<TimeSpan> spans = Arrays.asList(new TimeSpan(0, 10), new TimeSpan(10, 20), new TimeSpan(35, 40), new TimeSpan(100, 101));
        for (long at = -5; at < 110; at++) {
            boolean walked = false;
            for (TimeSpan span : spans) walked |= span.contains(at);
            assertEquals(walked, Intervals.containsInSorted(spans, at), "at " + at);
        }
        assertFalse(Intervals.containsInSorted(Collections.<TimeSpan>emptyList(), 0));
    }
}
