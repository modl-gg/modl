package gg.modl.minecraft.core.command;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.network.ModerationSessionService;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlayerQuerySuggestionsTest {
    private static final UUID VANISHED = UUID.randomUUID();
    private static final UUID VIEWER = UUID.randomUUID();

    @Test
    void onlinePlayerNamesReturnsSortedOnlineUsernamesOnly() {
        List<AbstractPlayer> players = Arrays.asList(
                new AbstractPlayer(UUID.randomUUID(), "zulu", true),
                new AbstractPlayer(UUID.randomUUID(), "Alpha", true),
                new AbstractPlayer(UUID.randomUUID(), "offline", false),
                new AbstractPlayer(UUID.randomUUID(), "bravo", true)
        );

        assertEquals(Arrays.asList("Alpha", "bravo", "zulu"),
                PlayerQuerySuggestions.onlinePlayerNames(players, player -> false));
    }

    @Test
    void vanishedPlayerIsOmittedForANormalViewer() {
        ModerationSessionService moderation = new ModerationSessionService();
        moderation.setVanished(VANISHED, true);

        assertEquals(Arrays.asList("Alpha", "bravo"), suggestionsFor(moderation, VIEWER));
    }

    @Test
    void vanishedPlayerIsIncludedForAViewerInStaffMode() {
        ModerationSessionService moderation = new ModerationSessionService();
        moderation.setVanished(VANISHED, true);
        moderation.enterStaffMode(VIEWER, false);

        assertEquals(Arrays.asList("Alpha", "bravo", "Hidden"), suggestionsFor(moderation, VIEWER));
    }

    @Test
    void vanishedPlayerIsIncludedForThemselves() {
        ModerationSessionService moderation = new ModerationSessionService();
        moderation.setVanished(VANISHED, true);

        assertEquals(Arrays.asList("Alpha", "bravo", "Hidden"), suggestionsFor(moderation, VANISHED));
    }

    @Test
    void vanishFilterKeepsSortingAndOfflineFilter() {
        ModerationSessionService moderation = new ModerationSessionService();
        moderation.setVanished(VANISHED, true);
        List<AbstractPlayer> players = Arrays.asList(
                new AbstractPlayer(UUID.randomUUID(), "zulu", true),
                new AbstractPlayer(VANISHED, "Hidden", true),
                new AbstractPlayer(UUID.randomUUID(), "offline", false),
                new AbstractPlayer(UUID.randomUUID(), "Alpha", true)
        );

        assertEquals(Arrays.asList("Alpha", "zulu"),
                PlayerQuerySuggestions.onlinePlayerNames(players, PlayerQuerySuggestions.hiddenFrom(moderation, VIEWER)));
    }

    private static List<String> suggestionsFor(ModerationSessionService moderation, UUID viewer) {
        List<AbstractPlayer> players = Arrays.asList(
                new AbstractPlayer(UUID.randomUUID(), "bravo", true),
                new AbstractPlayer(VANISHED, "Hidden", true),
                new AbstractPlayer(UUID.randomUUID(), "Alpha", true)
        );
        return PlayerQuerySuggestions.onlinePlayerNames(players, PlayerQuerySuggestions.hiddenFrom(moderation, viewer));
    }
}
