package gg.modl.minecraft.core.login;

import gg.modl.minecraft.api.PlayerNames;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.api.http.response.LoginCheckResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.locale.PunishmentMessageContext;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.sync.SyncService;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.Java8Collections;
import gg.modl.minecraft.core.util.PluginLogger;
import lombok.Builder;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Builder
public final class LoginCheck {
    private final HttpClientHolder httpClientHolder;
    private final Admissions admissions;
    private final LoginSkins loginSkins;
    private final LoginMessages messages;
    private final PunishmentMessageService punishmentMessages;
    private final SyncService syncService;
    private final ForwardedAddressNotice forwardedAddressNotice;
    private final InvalidNameNotice invalidNameNotice;
    private final Supplier<String> serverName;
    private final PluginLogger logger;

    public CompletableFuture<LoginVerdict> check(LoginAttempt attempt) {
        admissions.forget(attempt.getUuid());
        if (!PlayerNames.isValid(attempt.getUsername())) {
            invalidNameNotice.refused(attempt.getUuid());
            return CompletableFuture.completedFuture(LoginVerdict.refused(messages.invalidName()));
        }
        CompletableFuture<LoginVerdict> verdict;
        try {
            verdict = exchange(attempt);
        } catch (RuntimeException | LinkageError failure) {
            verdict = CompletableFuture.completedFuture(LoginVerdict.refused(messages.failure(failure)));
        }
        return verdict.thenApply(settled -> {
            if (!settled.isAdmitted()) LoginRefusalLog.refused(logger, attempt.getUsername(), settled.reasonWithoutCodes());
            return settled;
        });
    }

    public void forget(UUID uuid) {
        admissions.forget(uuid);
    }

    public ChatText unverifiable() {
        return messages.unverifiable();
    }

    private CompletableFuture<LoginVerdict> exchange(LoginAttempt attempt) {
        forwardedAddressNotice.observe(attempt.getIpAddress());
        PlayerLoginRequest request = new PlayerLoginRequest(attempt.getUuid().toString(), attempt.getUsername(),
                attempt.getIpAddress(), loginSkins.skinHashAtLogin(attempt.getUuid(), attempt.getNativeTexture()),
                serverName.get());
        CompletableFuture<LoginCheckResponse> checked = httpClientHolder.getClient().loginCheck(request);
        return Java8Collections.orTimeout(checked, LoginBudget.SECONDS, TimeUnit.SECONDS)
                .handle((response, failure) -> failure == null
                        ? settle(attempt.getUuid(), request, response)
                        : LoginVerdict.refused(messages.failure(failure)));
    }

    private LoginVerdict settle(UUID uuid, PlayerLoginRequest request, LoginCheckResponse response) {
        try {
            SimplePunishment ban = response.getActivePunishments().ban();
            if (ban != null) {
                ChatText reason = punishmentMessages.formatBanMessage(ban, PunishmentMessageContext.LOGIN);
                return LoginVerdict.refused(punishmentMessages.withAppealCodes(reason, response.getAppealCodes()), reason);
            }
            if (!response.getPendingStatWipes().isEmpty() && syncService.startStatWipesAtLogin(response.getPendingStatWipes())) {
                return LoginVerdict.refused(messages.statWipe());
            }
            admissions.admit(uuid, new Admission(request, response.getActivePunishments(), response.getFirstSeenAt(),
                    response.getAppealCodes()));
            return LoginVerdict.admitted();
        } catch (RuntimeException | LinkageError failure) {
            return LoginVerdict.refused(messages.failure(failure));
        }
    }
}
