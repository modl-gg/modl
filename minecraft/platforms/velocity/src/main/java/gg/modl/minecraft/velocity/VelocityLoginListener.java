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
import net.kyori.adventure.text.Component;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.concurrent.CompletableFuture;

final class VelocityLoginListener {
    private static final ResultedEvent.ComponentResult UNDECIDED =
            ResultedEvent.ComponentResult.denied(Component.text(LoginEntrance.LOCALE_UNAVAILABLE_REFUSAL));

    private final LoginEntrance entrance;
    private final Logger logger;
    private final VerdictDeadline deadline;

    VelocityLoginListener(LoginEntrance entrance, Logger logger) {
        this(entrance, logger, new VerdictDeadline());
    }

    VelocityLoginListener(LoginEntrance entrance, Logger logger, VerdictDeadline deadline) {
        this.entrance = entrance;
        this.logger = logger;
        this.deadline = deadline;
    }

    @SuppressWarnings("deprecation")
    @Subscribe(order = PostOrder.LATE)
    public @Nullable EventTask onLogin(LoginEvent event) {
        Player player = event.getPlayer();
        if (!event.getResult().isAllowed()) {
            entrance.skip(player.getUniqueId());
            return null;
        }
        ResultedEvent.ComponentResult allowed = event.getResult();
        event.setResult(UNDECIDED);
        CompletableFuture<LoginVerdict> verdict;
        try {
            verdict = deadline.enforceOn(entrance.admit(new LoginAttempt(player.getUniqueId(), player.getUsername(),
                    VelocityAddresses.of(player), VelocityTextures.of(player))));
        } catch (RuntimeException | Error failure) {
            apply(event, allowed, null, failure);
            return null;
        }
        return EventTask.resumeWhenComplete(verdict.handle((settled, failure) -> {
            apply(event, allowed, settled, failure);
            return null;
        }));
    }

    @SuppressWarnings("deprecation")
    private void apply(LoginEvent event, ResultedEvent.ComponentResult allowed, @Nullable LoginVerdict verdict,
                       @Nullable Throwable failure) {
        LoginVerdict settled = verdict;
        if (failure != null || settled == null) {
            logger.error("The login check for {} failed", event.getPlayer().getUsername(), failure);
            settled = LoginVerdict.refused(entrance.refusalTextAfterFailure());
        }
        event.setResult(settled.isAdmitted()
                ? allowed
                : ResultedEvent.ComponentResult.denied(VelocityChat.component(settled.refusalText())));
    }
}
