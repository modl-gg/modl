package gg.modl.minecraft.core.service;

import gg.modl.minecraft.core.cache.PlayerCooldowns;
import lombok.Getter;

import java.util.UUID;

public class ChatManagementService {
    private static final long MILLIS_PER_SECOND = 1000L;
    private static final String COOLDOWN_KEY = "slow_mode";

    private final PlayerCooldowns cooldowns;
    @Getter private volatile boolean chatEnabled = true;
    private volatile int slowModeSeconds = 0;

    public ChatManagementService(PlayerCooldowns cooldowns) {
        this.cooldowns = cooldowns;
    }

    public boolean toggleChat() {
        chatEnabled = !chatEnabled;
        return chatEnabled;
    }

    public void setSlowMode(int seconds) {
        this.slowModeSeconds = Math.max(0, seconds);
    }

    public void disableSlowMode() {
        this.slowModeSeconds = 0;
    }

    public boolean canSendMessage(UUID playerUuid, boolean isStaff) {
        return isStaff || (chatEnabled && remainingMs(playerUuid) == 0);
    }

    public boolean recordMessageSent(UUID playerUuid) {
        long window = slowModeWindowMs();
        return window == 0 || cooldowns.tryAcquire(playerUuid, COOLDOWN_KEY, window) != null;
    }

    public int getSlowModeRemaining(UUID playerUuid) {
        return (int) Math.ceil(remainingMs(playerUuid) / (double) MILLIS_PER_SECOND);
    }

    private long remainingMs(UUID playerUuid) {
        long window = slowModeWindowMs();
        return window == 0 ? 0 : cooldowns.remainingMs(playerUuid, COOLDOWN_KEY, window);
    }

    private long slowModeWindowMs() {
        return slowModeSeconds * MILLIS_PER_SECOND;
    }
}
