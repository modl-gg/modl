package gg.modl.minecraft.fabric.login;

import gg.modl.minecraft.core.boot.LoginEntrance;
import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.login.LoginBudget;
import gg.modl.minecraft.core.login.LoginVerdict;
import gg.modl.minecraft.core.util.PluginLogger;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class LoginGate<K> {
    static final long RESULT_MARGIN_SECONDS = 2;
    private static final long DEADLINE_NANOS = TimeUnit.SECONDS.toNanos(LoginBudget.SECONDS + RESULT_MARGIN_SECONDS);

    private final LoginEntrance entrance;
    private final PluginLogger logger;
    private final LongSupplier nanoClock;
    private final Map<K, PendingLogin> pending = new WeakHashMap<>();

    public LoginGate(LoginEntrance entrance, PluginLogger logger, LongSupplier nanoClock) {
        this.entrance = entrance;
        this.logger = logger;
        this.nanoClock = nanoClock;
    }

    public synchronized LoginStep step(K connection, Supplier<LoginAttempt> attempt) {
        PendingLogin login = pending.get(connection);
        if (login == null) {
            login = start(attempt.get());
            pending.put(connection, login);
        }
        LoginStep step = login.step(nanoClock.getAsLong());
        if (step != LoginStep.waiting()) pending.remove(connection);
        return step;
    }

    public synchronized void skip(K connection, UUID player) {
        pending.remove(connection);
        entrance.skip(player);
    }

    public synchronized void abandon(K connection) {
        pending.remove(connection);
    }

    private PendingLogin start(LoginAttempt attempt) {
        CompletableFuture<LoginVerdict> verdict;
        try {
            verdict = entrance.admit(attempt);
        } catch (RuntimeException failure) {
            logger.warning("The login check for " + attempt.getUsername() + " failed: " + failure);
            verdict = CompletableFuture.completedFuture(LoginVerdict.refused(entrance.refusalAfterFailure()));
        }
        return new PendingLogin(attempt.getUsername(), verdict, nanoClock.getAsLong() + DEADLINE_NANOS);
    }

    private final class PendingLogin {
        private final String username;
        private final CompletableFuture<LoginVerdict> verdict;
        private final long deadline;

        private PendingLogin(String username, CompletableFuture<LoginVerdict> verdict, long deadline) {
            this.username = username;
            this.verdict = verdict;
            this.deadline = deadline;
        }

        private LoginStep step(long now) {
            if (!verdict.isDone()) {
                if (now - deadline < 0) return LoginStep.waiting();
                verdict.cancel(false);
                logger.warning("The login check for " + username + " did not answer in time");
                return LoginStep.refused(entrance.refusalAfterFailure());
            }
            LoginVerdict settled;
            try {
                settled = verdict.join();
            } catch (RuntimeException failure) {
                logger.warning("The login check for " + username + " failed: " + failure);
                return LoginStep.refused(entrance.refusalAfterFailure());
            }
            return settled.isAdmitted() ? LoginStep.proceeding() : LoginStep.refused(settled.refusal());
        }
    }
}
