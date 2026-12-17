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
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.concurrent.CompletableFuture;

@RequiredArgsConstructor
final class VelocityLoginListener {
    private final LoginEntrance entrance;
    private final Logger logger;

    @SuppressWarnings("deprecation")
    @Subscribe(order = PostOrder.LATE)
    public @Nullable EventTask onLogin(LoginEvent event) {
        Player player = event.getPlayer();
        if (!event.getResult().isAllowed()) {
            entrance.skip(player.getUniqueId());
            return null;
        }
        CompletableFuture<LoginVerdict> verdict;
        try {
            verdict = entrance.admit(new LoginAttempt(player.getUniqueId(), player.getUsername(),
                    player.getRemoteAddress().getAddress().getHostAddress(), VelocityTextures.of(player)));
        } catch (RuntimeException failure) {
            apply(event, null, failure);
            return null;
        }
        return EventTask.resumeWhenComplete(verdict.handle((settled, failure) -> {
            apply(event, settled, failure);
            return null;
        }));
    }

    @SuppressWarnings("deprecation")
    private void apply(LoginEvent event, @Nullable LoginVerdict verdict, @Nullable Throwable failure) {
        LoginVerdict settled = verdict;
        if (failure != null || settled == null) {
            logger.error("The login check for {} failed", event.getPlayer().getUsername(), failure);
            settled = LoginVerdict.refused(entrance.refusalTextAfterFailure());
        }
        if (!settled.isAdmitted()) {
            event.setResult(ResultedEvent.ComponentResult.denied(VelocityChat.component(settled.refusalText())));
        }
    }
}
