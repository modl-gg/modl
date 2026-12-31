package gg.modl.minecraft.spigot.features;

import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.replay.recording.ReplayRecorder;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SwingReadsTest {
    private static final UUID PLAYER = UUID.randomUUID();

    private final FeatureScheduler scheduler = mock(FeatureScheduler.class);
    private final ReplayRecorder recorder = mock(ReplayRecorder.class);
    private final List<Runnable> nextTick = new ArrayList<>();
    private final List<InteractionHand> recorded = new ArrayList<>();
    private final Handle handle = new Handle();
    private final SwingingPlayer player = mock(SwingingPlayer.class);
    private final SwingReads swings = new SwingReads(scheduler, recorder);

    @BeforeEach
    void aRecordedPlayer() {
        when(player.getUniqueId()).thenReturn(PLAYER);
        when(player.getHandle()).thenReturn(handle);
        when(recorder.isRecording(PLAYER)).thenReturn(true);
        doAnswer(call -> nextTick.add(call.getArgument(1))).when(scheduler).runForPlayerLater(eq(PLAYER), any(Runnable.class), eq(1L));
        doAnswer(call -> recorded.add(call.getArgument(1))).when(recorder).serverSwing(eq(PLAYER), any());
    }

    @Test
    void aNewSwingIsReadOnceWithItsHand() {
        swings.start(player);

        handle.currentSwing = swing(Hand.MAIN_HAND, AnimationType.WHACK);
        tick();
        tick();
        handle.currentSwing = swing(Hand.OFF_HAND, AnimationType.STAB);
        tick();
        handle.currentSwing = null;
        tick();

        assertEquals(Arrays.asList(InteractionHand.MAIN_HAND, InteractionHand.OFF_HAND), recorded);
        verify(recorder).serverSwings(PLAYER, true);
    }

    @Test
    void theSameSwingStartedAgainIsReadAgain() {
        swings.start(player);

        handle.currentSwing = swing(Hand.MAIN_HAND, AnimationType.WHACK);
        tick();
        handle.currentSwing = swing(Hand.MAIN_HAND, AnimationType.WHACK);
        tick();

        assertEquals(Arrays.asList(InteractionHand.MAIN_HAND, InteractionHand.MAIN_HAND), recorded);
    }

    @Test
    void aSwingWithoutAnAnimationMovesNoArm() {
        swings.start(player);

        handle.currentSwing = swing(Hand.MAIN_HAND, AnimationType.NONE);
        tick();

        assertTrue(recorded.isEmpty());
    }

    @Test
    void aSwingFromBeforeTheRecordingIsNotRead() {
        handle.currentSwing = swing(Hand.MAIN_HAND, AnimationType.WHACK);

        swings.start(player);
        tick();

        assertTrue(recorded.isEmpty());
    }

    @Test
    void aRecordingThatEndedIsReadNoMore() {
        swings.start(player);
        when(recorder.isRecording(PLAYER)).thenReturn(false);
        handle.currentSwing = swing(Hand.MAIN_HAND, AnimationType.WHACK);
        tick();
        assertTrue(recorded.isEmpty());
        assertTrue(nextTick.isEmpty());

        when(recorder.isRecording(PLAYER)).thenReturn(true);
        swings.start(player);
        swings.forget(PLAYER);
        handle.currentSwing = swing(Hand.MAIN_HAND, AnimationType.WHACK);
        tick();
        assertTrue(recorded.isEmpty());
        assertTrue(nextTick.isEmpty());
    }

    @Test
    void aSwingThatCanNoLongerBeReadIsLeftToThePackets() {
        swings.start(player);
        when(player.getHandle()).thenThrow(new IllegalStateException("unreadable"));
        tick();

        verify(recorder).serverSwings(PLAYER, false);
        assertTrue(nextTick.isEmpty());
    }

    @Test
    void aRecordingThatStartsAgainIsReadOnceATick() {
        swings.start(player);
        swings.start(player);
        tick();
        assertEquals(1, nextTick.size());

        handle.currentSwing = swing(Hand.MAIN_HAND, AnimationType.WHACK);
        tick();

        assertEquals(Collections.singletonList(InteractionHand.MAIN_HAND), recorded);
    }

    @Test
    void aServerWithoutAReadableSwingIsLeftToThePackets() {
        swings.start(mock(Player.class));
        OlderPlayer older = mock(OlderPlayer.class);
        when(older.getHandle()).thenReturn(new Object());
        swings.start(older);
        when(player.getHandle()).thenThrow(new IllegalStateException("another region"));
        swings.start(player);

        verifyNoInteractions(scheduler, recorder);
    }

    private void tick() {
        List<Runnable> due = new ArrayList<>(nextTick);
        nextTick.clear();
        due.forEach(Runnable::run);
    }

    private static Swing swing(Hand hand, AnimationType type) {
        return new Swing(hand, new Animation(type));
    }

    public enum Hand {
        MAIN_HAND, OFF_HAND
    }

    public enum AnimationType {
        NONE, WHACK, STAB
    }

    public record Animation(AnimationType type) {
    }

    public record Swing(Hand hand, Animation animation) {
    }

    public static class Handle {
        private @Nullable Swing currentSwing;

        public @Nullable Swing getCurrentSwing() {
            return currentSwing;
        }
    }

    public interface SwingingPlayer extends Player {
        Handle getHandle();
    }

    public interface OlderPlayer extends Player {
        Object getHandle();
    }
}
