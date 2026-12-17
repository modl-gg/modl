package com.velocitypowered.proxy.command;

import java.util.concurrent.CompletableFuture;

public final class VelocityCommandManager {
    public CompletableFuture<Boolean> executeAsync(Object source, String command) {
        return CompletableFuture.completedFuture(!command.isEmpty());
    }
}
