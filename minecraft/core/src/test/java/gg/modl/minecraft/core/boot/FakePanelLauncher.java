package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.embedded.EmbeddedServerHandle;
import gg.modl.minecraft.core.embedded.PanelLauncher;
import gg.modl.minecraft.core.embedded.PanelRestarts;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;

final class FakePanelLauncher implements PanelLauncher {
    final List<String> stalls = new CopyOnWriteArrayList<>();
    final AtomicInteger launches = new AtomicInteger();
    final AtomicInteger shutdowns = new AtomicInteger();
    volatile PanelRestarts restarts = reason -> { };
    private final IntFunction<CompletableFuture<EmbeddedServerHandle>> launchNumber;

    FakePanelLauncher(IntFunction<CompletableFuture<EmbeddedServerHandle>> launchNumber) {
        this.launchNumber = launchNumber;
    }

    static FakePanelLauncher always(CompletableFuture<EmbeddedServerHandle> launch) {
        return new FakePanelLauncher(number -> launch);
    }

    @Override
    public CompletableFuture<EmbeddedServerHandle> launch(PanelRestarts given) {
        restarts = given;
        return launchNumber.apply(launches.getAndIncrement());
    }

    @Override
    public void recordStall(String reason) {
        stalls.add(reason);
    }

    @Override
    public void shutdown() {
        shutdowns.incrementAndGet();
    }
}
