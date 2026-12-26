package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.locale.LocaleManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WatchPlayerCommandTest {
    private static final String EMOJI = "\uD83D\uDE00";

    @Test
    void theReasonLimitCountsCharactersLikeTheBackendAndNotTheirUtf16Units() {
        assertTrue(WatchPlayerCommand.withinReasonLimit(repeated(WatchPlayerCommand.MAX_REASON_LENGTH)));
        assertFalse(WatchPlayerCommand.withinReasonLimit(repeated(WatchPlayerCommand.MAX_REASON_LENGTH + 1)));
    }

    @ParameterizedTest
    @MethodSource("gg.modl.minecraft.core.support.BundledLocales#names")
    void everyLocaleNamesTheLengthOfAWatchWithoutAPluralForm(String locale) {
        LocaleManager messages = new LocaleManager(locale);

        for (int hours : new int[] {1, 2, 5, 21}) {
            String message = WatchPlayerCommand.addedMessage(messages, "Steve", hours).plainText();
            assertTrue(message.contains("Steve") && message.contains(hours + "h"), message);
        }
    }

    @Test
    void aWatchIsConfirmedWithItsLength() {
        LocaleManager messages = new LocaleManager("en_US");

        assertEquals("Steve is watched for 1h.", WatchPlayerCommand.addedMessage(messages, "Steve", 1).plainText());
        assertEquals("Steve is watched for 3d.", WatchPlayerCommand.addedMessage(messages, "Steve", 72).plainText());
    }

    private static String repeated(int count) {
        return String.join("", Collections.nCopies(count, EMOJI));
    }
}
