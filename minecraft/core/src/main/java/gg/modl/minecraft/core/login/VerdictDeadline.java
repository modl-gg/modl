package gg.modl.minecraft.core.login;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

public final class VerdictDeadline {
    private static final long RESULT_MARGIN_SECONDS = 2;
    private static final long IDLE_SECONDS = 30;
    private static final String THREAD = "modl-login-deadline";

    private final long limitMillis;
    private final ScheduledThreadPoolExecutor timer;

    public VerdictDeadline() {
        this(TimeUnit.SECONDS.toMillis(LoginBudget.SECONDS + RESULT_MARGIN_SECONDS));
    }

    public VerdictDeadline(long limitMillis) {
        this.limitMillis = limitMillis;
        this.timer = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, THREAD);
            thread.setDaemon(true);
            return thread;
        });
        timer.setKeepAliveTime(IDLE_SECONDS, TimeUnit.SECONDS);
        timer.allowCoreThreadTimeOut(true);
        timer.setRemoveOnCancelPolicy(true);
    }

    public CompletableFuture<LoginVerdict> enforceOn(CompletableFuture<LoginVerdict> verdict) {
        CompletableFuture<LoginVerdict> expired = new CompletableFuture<>();
        ScheduledFuture<?> expiry = timer.schedule(() -> {
            expired.completeExceptionally(new TimeoutException("The login check did not answer in time"));
            verdict.cancel(false);
        }, limitMillis, TimeUnit.MILLISECONDS);
        return verdict.applyToEither(expired, Function.identity()).whenComplete((settled, failure) -> expiry.cancel(false));
    }
}
