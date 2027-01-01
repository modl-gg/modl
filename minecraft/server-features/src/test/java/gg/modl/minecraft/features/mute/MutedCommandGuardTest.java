package gg.modl.minecraft.features.mute;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.ChatMuteRoster;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MutedCommandGuardTest {
    private final UUID player = UUID.randomUUID();
    private final ChatMuteRoster mutes = new ChatMuteRoster();
    private final FeaturesLocaleManager locale = new FeaturesLocaleManager(new LocaleManager());

    @BeforeEach
    void muteThePlayer() {
        mutes.useMutedCommands(Arrays.asList("tell", "me"));
        mutes.mute(player, mute(null));
    }

    @Test
    void aMutedPlayerCannotUseAMutedCommandUnderAnyOfItsNames() {
        MutedCommandGuard guard = guard(PanelUrl.of("https://panel.example.com"));

        assertTrue(plain(guard.refusal(player, "/tell tigerbong hi")).contains("Spam"));
        assertNotNull(guard.refusal(player, "/minecraft:tell tigerbong hi"));
        assertNotNull(guard.refusal(player, "/w tigerbong hi"));
        assertNull(guard.refusal(player, "/spawn"));
        assertNull(guard.refusal(UUID.randomUUID(), "/tell tigerbong hi"));
    }

    @Test
    void anEndedMuteNoLongerBlocks() {
        MutedCommandGuard guard = guard(PanelUrl.of("https://panel.example.com"));

        mutes.mute(player, mute(System.currentTimeMillis() - 1));
        assertNull(guard.refusal(player, "/me waves"));
    }

    @Test
    void theCommandIsStillRefusedWhileThePanelAddressIsUnknown() {
        ChatText refusal = guard(PanelUrl.unresolved()).refusal(player, "/me waves");

        assertEquals("You are muted.", plain(refusal));
    }

    private MutedCommandGuard guard(PanelUrl panelUrl) {
        return new MutedCommandGuard(mutes, locale, panelUrl,
                label -> label.equals("w") ? Arrays.asList("w", "tell") : Collections.singletonList(label));
    }

    private static String plain(ChatText text) {
        return text.plainText();
    }

    private static SimplePunishment mute(Long until) {
        return new SimplePunishment("MUTE", "MUTE", until, "Spam", "ABC123", "Mod", 5L, "Spam", true, 1, false, true, false);
    }
}
