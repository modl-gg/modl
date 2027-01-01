package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PanelWatchdogTest {
    private static final long CHECK_NANOS = TimeUnit.SECONDS.toNanos(10);
    private static final int CHECKS_PER_MINUTE = 6;

    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final ScriptedPanel panel = new ScriptedPanel();
    private long now;
    private final PanelWatchdog watchdog = new PanelWatchdog(panel, () -> now, logger);

    @Test
    void aPanelIsRestartedAfterAMinuteOfSilence() {
        panel.answering = false;

        checks(CHECKS_PER_MINUTE);
        assertEquals(0, panel.restarts);
        checks(1);

        assertEquals(1, panel.restarts);
    }

    @Test
    void oneAnswerStartsTheMinuteAgain() {
        panel.answering = false;
        checks(CHECKS_PER_MINUTE);
        panel.answering = true;
        checks(1);
        panel.answering = false;

        checks(CHECKS_PER_MINUTE);

        assertEquals(0, panel.restarts);
    }

    @Test
    void aStartingUpdatingOrMovingPanelIsLeftAlone() {
        panel.answering = false;
        checks(CHECKS_PER_MINUTE);
        panel.expected = false;
        checks(CHECKS_PER_MINUTE * 10);
        panel.expected = true;

        checks(CHECKS_PER_MINUTE);

        assertEquals(0, panel.restarts);
    }

    @Test
    void itGivesUpAfterThreeRestartsAndSaysSoOnce() {
        panel.answering = false;

        checks(CHECKS_PER_MINUTE * 30);

        assertEquals(PanelWatchdog.MOST_RESTARTS, panel.restarts);
        assertEquals(Collections.singletonList("The built-in panel stopped answering again after 3 restarts within an hour."
                + " Restart the Minecraft server to bring it back."), logger.severes());
    }

    @Test
    void anHourLaterItTriesAgain() {
        panel.answering = false;

        checks(CHECKS_PER_MINUTE * 70);

        assertTrue(panel.restarts > PanelWatchdog.MOST_RESTARTS);
        assertTrue(panel.restarts <= 2 * PanelWatchdog.MOST_RESTARTS);
    }

    private void checks(int count) {
        for (int check = 0; check < count; check++) {
            now += CHECK_NANOS;
            watchdog.check();
        }
    }

    private static final class ScriptedPanel implements PanelWatchdog.Panel {
        private boolean expected = true;
        private boolean answering = true;
        private int restarts;

        @Override
        public boolean shouldAnswer() {
            return expected;
        }

        @Override
        public boolean answers() {
            return answering;
        }

        @Override
        public void restart() {
            restarts++;
        }
    }
}
