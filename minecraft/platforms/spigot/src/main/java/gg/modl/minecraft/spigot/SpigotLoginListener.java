package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.boot.LoginEntrance;
import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.login.LoginBudget;
import gg.modl.minecraft.core.login.LoginVerdict;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class SpigotLoginListener implements Listener {
    private static final long RESULT_MARGIN_SECONDS = 2;

    private final LoginEntrance entrance;
    private final PluginLogger logger;
    private final SkinTextureSource preLoginTextures;
    private final SpigotDisconnects disconnects;

    public SpigotLoginListener(LoginEntrance entrance, PluginLogger logger, SpigotDisconnects disconnects) {
        this.entrance = entrance;
        this.logger = logger;
        this.disconnects = disconnects;
        this.preLoginTextures = NativeSkinTextures.detect(AsyncPlayerPreLoginEvent.class, logger);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAsyncPlayerPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            entrance.skip(event.getUniqueId());
            return;
        }
        LoginVerdict verdict = await(event);
        if (!verdict.isAdmitted()) disconnects.refuse(event, ChatText.fromLegacy(verdict.refusal()));
    }

    private LoginVerdict await(AsyncPlayerPreLoginEvent event) {
        try {
            LoginAttempt attempt = new LoginAttempt(event.getUniqueId(), event.getName(),
                    event.getAddress().getHostAddress(), preLoginTexture(event));
            return entrance.admit(attempt).get(LoginBudget.SECONDS + RESULT_MARGIN_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return LoginVerdict.refused(entrance.refusalAfterFailure());
        } catch (ExecutionException | TimeoutException | RuntimeException failure) {
            logger.warning("The login check for " + event.getName() + " failed: " + failure);
            return LoginVerdict.refused(entrance.refusalAfterFailure());
        }
    }

    private @Nullable String preLoginTexture(AsyncPlayerPreLoginEvent event) {
        try {
            return preLoginTextures.texturesOf(event);
        } catch (ReflectiveOperationException | ClassCastException unreadable) {
            logger.debug("The pre-login skin texture of " + event.getUniqueId() + " could not be read: " + unreadable);
            return null;
        }
    }
}
