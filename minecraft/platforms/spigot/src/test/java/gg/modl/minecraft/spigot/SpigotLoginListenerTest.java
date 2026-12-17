package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.boot.LoginEntrance;
import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.login.LoginVerdict;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpigotLoginListenerTest {
    private static final UUID PLAYER = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

    private final LoginEntrance entrance = mock(LoginEntrance.class);
    private final SpigotLoginListener listener =
            new SpigotLoginListener(entrance, PluginLogger.fromJul(Logger.getLogger("test")), TestChats.disconnects());

    @Test
    void aRefusedLoginIsDisallowedWithTheRefusal() throws Exception {
        when(entrance.admit(any())).thenReturn(CompletableFuture.completedFuture(LoginVerdict.refused(ChatText.fromLegacy("You are banned"))));
        AsyncPlayerPreLoginEvent event = event();

        listener.onAsyncPlayerPreLogin(event);

        assertEquals(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, event.getLoginResult());
        assertEquals("You are banned", event.getKickMessage());
        verify(entrance).admit(new LoginAttempt(PLAYER, "modltester", "203.0.113.7", null));
    }

    @Test
    void anAdmittedLoginIsLeftAllowed() throws Exception {
        when(entrance.admit(any())).thenReturn(CompletableFuture.completedFuture(LoginVerdict.admitted()));
        AsyncPlayerPreLoginEvent event = event();

        listener.onAsyncPlayerPreLogin(event);

        assertEquals(AsyncPlayerPreLoginEvent.Result.ALLOWED, event.getLoginResult());
    }

    @Test
    void aLoginTheServerOrAnotherPluginRefusedIsNeverChecked() throws Exception {
        AsyncPlayerPreLoginEvent event = event();
        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_WHITELIST, "You are not whitelisted");

        listener.onAsyncPlayerPreLogin(event);

        verify(entrance, never()).admit(any());
        verify(entrance).skip(event.getUniqueId());
        assertEquals(AsyncPlayerPreLoginEvent.Result.KICK_WHITELIST, event.getLoginResult());
    }

    @Test
    void aCheckThatFailsRefusesTheLogin() throws Exception {
        CompletableFuture<LoginVerdict> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("boom"));
        when(entrance.admit(any())).thenReturn(failed);
        when(entrance.refusalTextAfterFailure()).thenReturn(ChatText.literal("could not be checked"));
        AsyncPlayerPreLoginEvent event = event();

        listener.onAsyncPlayerPreLogin(event);

        assertEquals(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, event.getLoginResult());
        assertEquals("could not be checked", event.getKickMessage());
    }

    @SuppressWarnings("deprecation")
    private static AsyncPlayerPreLoginEvent event() throws Exception {
        return new AsyncPlayerPreLoginEvent("modltester", InetAddress.getByName("203.0.113.7"), PLAYER);
    }
}
