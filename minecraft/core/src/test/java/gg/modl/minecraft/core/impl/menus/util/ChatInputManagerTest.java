package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatInputManagerTest {
    private static final UUID STAFF = UUID.randomUUID();

    private final FakePlatform platform = new FakePlatform();
    private final AtomicLong nowMillis = new AtomicLong(1_000_000L);
    private final ChatInputManager chatInput =
        new ChatInputManager(platform, new MapLocaleManager().withFallback(path -> path), nowMillis::get);
    private final List<String> answers = new ArrayList<>();
    private final AtomicBoolean cancelled = new AtomicBoolean();

    @Test
    void anExpiredPromptLetsTheNextChatMessageThrough() {
        chatInput.requestInput(STAFF, ChatText.literal("Duration"), answers::add, () -> cancelled.set(true));
        nowMillis.addAndGet(61_000L);

        assertFalse(chatInput.handleChat(STAFF, "hello"));

        assertTrue(answers.isEmpty());
        assertTrue(cancelled.get());
        assertEquals(1, timedOutNotices());
        assertFalse(chatInput.handleChat(STAFF, "hello again"));
        chatInput.cleanupExpired();
        assertEquals(1, timedOutNotices());
    }

    @Test
    void aPromptWithinItsWindowStillTakesTheAnswer() {
        chatInput.requestInput(STAFF, ChatText.literal("Duration"), answers::add, () -> cancelled.set(true));
        nowMillis.addAndGet(59_000L);

        assertTrue(chatInput.handleChat(STAFF, "1h"));

        assertEquals(1, answers.size());
        assertEquals("1h", answers.get(0));
        assertEquals(0, timedOutNotices());
    }

    @Test
    void aNewPromptReplacesTheOldOneWithoutCancellingIt() {
        List<String> secondAnswers = new ArrayList<>();
        AtomicBoolean secondCancelled = new AtomicBoolean();
        chatInput.requestInput(STAFF, ChatText.literal("Duration"), answers::add, () -> cancelled.set(true));
        chatInput.requestInput(STAFF, ChatText.literal("Reason"), secondAnswers::add, () -> secondCancelled.set(true));

        assertFalse(cancelled.get());
        assertTrue(chatInput.handleChat(STAFF, "griefing"));

        assertTrue(answers.isEmpty());
        assertEquals(1, secondAnswers.size());
        assertEquals("griefing", secondAnswers.get(0));
        assertFalse(cancelled.get());
        assertFalse(secondCancelled.get());
    }

    private long timedOutNotices() {
        return platform.sentMessages().stream().filter(sent -> sent.message().equals("menus.chat_input.timed_out")).count();
    }

    @Test
    void skippingAnOptionalPromptAnswersWithNothing() {
        chatInput.requestOptionalInput(STAFF, ChatText.literal("Reason"), answers::add, () -> cancelled.set(true));

        assertTrue(chatInput.handleChat(STAFF, "SKIP"));

        assertEquals(1, answers.size());
        assertNull(answers.get(0));
        assertFalse(cancelled.get());
    }

    @Test
    void anOptionalPromptShowsTheSkipHint() {
        chatInput.requestOptionalInput(STAFF, ChatText.literal("Reason"), answers::add, () -> cancelled.set(true));

        assertTrue(platform.sentMessages().stream().anyMatch(sent -> sent.message().equals("menus.chat_input.optional_hint")));
    }

    @Test
    void cancelStillCancelsAnOptionalPrompt() {
        chatInput.requestOptionalInput(STAFF, ChatText.literal("Reason"), answers::add, () -> cancelled.set(true));

        assertTrue(chatInput.handleChat(STAFF, "cancel"));

        assertTrue(answers.isEmpty());
        assertTrue(cancelled.get());
    }

    @Test
    void aRequiredPromptTakesSkipAsItsAnswer() {
        chatInput.requestInput(STAFF, ChatText.literal("Reason"), answers::add, () -> cancelled.set(true));

        assertTrue(chatInput.handleChat(STAFF, "skip"));

        assertEquals(1, answers.size());
        assertEquals("skip", answers.get(0));
        assertTrue(platform.sentMessages().stream().anyMatch(sent -> sent.message().equals("menus.chat_input.hint")));
    }
}
