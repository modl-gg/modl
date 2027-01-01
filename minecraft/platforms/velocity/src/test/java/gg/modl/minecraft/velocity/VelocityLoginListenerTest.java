package gg.modl.minecraft.velocity;

import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.ResultedEvent;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.proxy.Player;
import gg.modl.minecraft.core.boot.LoginEntrance;
import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.login.LoginVerdict;
import gg.modl.minecraft.core.login.VerdictDeadline;
import gg.modl.minecraft.core.text.ChatText;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VelocityLoginListenerTest {
    private static final UUID PLAYER = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

    private final LoginEntrance entrance = mock(LoginEntrance.class);
    private final Player player = mock(Player.class);
    private final LoginEvent event = new LoginEvent(player);
    private final CompletableFuture<LoginVerdict> verdict = new CompletableFuture<>();
    private final VelocityLoginListener listener = new VelocityLoginListener(entrance, mock(Logger.class));

    @BeforeEach
    void aPlayerLogsIn() {
        when(player.getUniqueId()).thenReturn(PLAYER);
        when(player.getUsername()).thenReturn("Steve");
        when(player.getRemoteAddress()).thenReturn(new InetSocketAddress(InetAddress.getLoopbackAddress(), 25565));
        when(player.getGameProfileProperties()).thenReturn(List.of());
        when(entrance.admit(new LoginAttempt(PLAYER, "Steve", "127.0.0.1", null))).thenReturn(verdict);
    }

    @Test
    void aLoginAnotherPluginDeniedAsksNothing() {
        event.setResult(ResultedEvent.ComponentResult.denied(Component.text("The network is full")));

        assertNull(listener.onLogin(event));

        verify(entrance).skip(PLAYER);
        verify(entrance, never()).admit(any());
        assertEquals(Optional.of(Component.text("The network is full")), event.getResult().getReasonComponent());
    }

    @Test
    void aRefusedLoginWaitsForTheVerdictAndIsDenied() {
        EventTaskRun run = EventTaskRun.of(startedCheck());
        assertFalse(run.isResumed());

        verdict.complete(LoginVerdict.refused(ChatText.literal("You are banned")));

        assertTrue(run.isResumed());
        assertFalse(event.getResult().isAllowed());
        assertEquals(Optional.of(Component.text("You are banned")), event.getResult().getReasonComponent());
    }

    @Test
    void anAdmittedLoginKeepsItsResult() {
        ResultedEvent.ComponentResult before = event.getResult();
        EventTaskRun run = EventTaskRun.of(startedCheck());

        verdict.complete(LoginVerdict.admitted());

        assertTrue(run.isResumed());
        assertEquals(before, event.getResult());
        assertTrue(event.getResult().isAllowed());
    }

    @Test
    void aFailedCheckDeniesTheLogin() {
        when(entrance.refusalTextAfterFailure()).thenReturn(ChatText.literal("Your bans could not be checked"));
        EventTaskRun run = EventTaskRun.of(startedCheck());

        verdict.completeExceptionally(new IllegalStateException("no answer"));

        assertTrue(run.isResumed());
        assertEquals(Optional.of(Component.text("Your bans could not be checked")), event.getResult().getReasonComponent());
    }

    @Test
    void aCheckThatNeverAnswersDeniesTheLogin() throws InterruptedException {
        when(entrance.refusalTextAfterFailure()).thenReturn(ChatText.literal("Your bans could not be checked"));
        VelocityLoginListener impatient = new VelocityLoginListener(entrance, mock(Logger.class), new VerdictDeadline(50));
        EventTaskRun run = EventTaskRun.of(impatient.onLogin(event));
        assertFalse(event.getResult().isAllowed());

        assertTrue(run.awaitResumed(10));

        assertFalse(event.getResult().isAllowed());
        assertEquals(Optional.of(Component.text("Your bans could not be checked")), event.getResult().getReasonComponent());
    }

    @Test
    void aCheckThatRunsOutOfMemoryDeniesTheLogin() {
        when(entrance.admit(any())).thenThrow(new OutOfMemoryError("simulated"));
        when(entrance.refusalTextAfterFailure()).thenReturn(ChatText.literal("Your bans could not be checked"));

        assertNull(listener.onLogin(event));

        assertFalse(event.getResult().isAllowed());
    }

    @Test
    void aCheckThatCannotStartDeniesTheLogin() {
        when(entrance.admit(any())).thenThrow(new IllegalStateException("stopped"));
        when(entrance.refusalTextAfterFailure()).thenReturn(ChatText.literal("Your bans could not be checked"));

        assertNull(listener.onLogin(event));

        assertFalse(event.getResult().isAllowed());
    }

    @Test
    @SuppressWarnings("deprecation")
    void theLoginIsDecidedAfterOtherPlugins() throws NoSuchMethodException {
        assertEquals(PostOrder.LATE, VelocityLoginListener.class.getMethod("onLogin", LoginEvent.class)
                .getAnnotation(Subscribe.class).order());
    }

    private EventTask startedCheck() {
        EventTask task = listener.onLogin(event);
        if (task == null) throw new AssertionError("the login was decided without waiting for the check");
        return task;
    }
}
