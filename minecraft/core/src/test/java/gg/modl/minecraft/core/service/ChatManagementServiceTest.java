package gg.modl.minecraft.core.service;

import gg.modl.minecraft.core.cache.PlayerCooldowns;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatManagementServiceTest {
    private static final UUID PLAYER = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final ChatManagementService chat = new ChatManagementService(new PlayerCooldowns(now::get));

    @Test
    void withoutSlowModeEveryMessageIsAllowed() {
        assertTrue(chat.recordMessageSent(PLAYER));
        assertTrue(chat.recordMessageSent(PLAYER));
        assertTrue(chat.canSendMessage(PLAYER, false));
        assertEquals(0, chat.getSlowModeRemaining(PLAYER));
    }

    @Test
    void slowModeAllowsOneMessagePerWindow() {
        chat.setSlowMode(10);

        assertTrue(chat.recordMessageSent(PLAYER));
        assertFalse(chat.recordMessageSent(PLAYER));
        assertFalse(chat.canSendMessage(PLAYER, false));
        assertEquals(10, chat.getSlowModeRemaining(PLAYER));

        now.addAndGet(9_001);
        assertFalse(chat.canSendMessage(PLAYER, false));
        assertEquals(1, chat.getSlowModeRemaining(PLAYER));

        now.addAndGet(999);
        assertTrue(chat.canSendMessage(PLAYER, false));
        assertTrue(chat.recordMessageSent(PLAYER));
    }

    @Test
    void staffAreNeitherSlowedNorSilenced() {
        chat.setSlowMode(10);
        chat.recordMessageSent(PLAYER);
        chat.toggleChat();

        assertTrue(chat.canSendMessage(PLAYER, true));
        assertFalse(chat.canSendMessage(PLAYER, false));
    }

    @Test
    void turningSlowModeOffFreesTheNextMessage() {
        chat.setSlowMode(10);
        chat.recordMessageSent(PLAYER);

        chat.disableSlowMode();

        assertTrue(chat.canSendMessage(PLAYER, false));
        assertTrue(chat.recordMessageSent(PLAYER));
    }
}
