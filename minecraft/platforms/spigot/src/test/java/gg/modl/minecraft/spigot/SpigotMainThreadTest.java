package gg.modl.minecraft.spigot;

import gg.modl.minecraft.spigot.features.folia.FoliaScheduler;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class SpigotMainThreadTest {
    private final JavaPlugin plugin = mock(JavaPlugin.class);
    private final FoliaScheduler foliaScheduler = mock(FoliaScheduler.class);
    private final BukkitScheduler scheduler = mock(BukkitScheduler.class);
    private final AtomicInteger runs = new AtomicInteger();
    private final Runnable task = runs::incrementAndGet;
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void startServer() {
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        when(plugin.isEnabled()).thenReturn(true);
    }

    @AfterEach
    void stopServer() {
        bukkit.close();
    }

    @Test
    void thePrimaryThreadRunsTheTaskAtOnceEvenWhileThePluginIsBeingDisabled() {
        onPrimaryThread(true);
        mainThread(false).run(task);
        when(plugin.isEnabled()).thenReturn(false);
        mainThread(false).run(task);

        assertEquals(2, runs.get());
        verifyNoInteractions(scheduler);
    }

    @Test
    void anotherThreadSchedulesTheTaskOnce() {
        onPrimaryThread(false);

        mainThread(false).run(task);

        assertEquals(0, runs.get());
        scheduled(1).get(0).run();
        assertEquals(1, runs.get());
        verifyNoMoreInteractions(scheduler);
    }

    @Test
    void tasksOfOneTickKeepTheirOrderOnAServerThatRunsThemInAnother() {
        onPrimaryThread(false);
        SpigotMainThread mainThread = mainThread(false);
        List<String> order = new ArrayList<>();
        for (String step : Arrays.asList("first", "second", "third", "fourth")) mainThread.run(() -> order.add(step));

        List<Runnable> tick = new ArrayList<>(scheduled(4));
        Collections.reverse(tick);
        tick.forEach(Runnable::run);

        assertEquals(Arrays.asList("first", "second", "third", "fourth"), order);
    }

    @Test
    void aTaskForTheNextTickIsScheduledFromThePrimaryThreadToo() {
        onPrimaryThread(true);

        mainThread(false).runNextTick(task);

        assertEquals(0, runs.get());
        scheduled(1).get(0).run();
        assertEquals(1, runs.get());
    }

    @Test
    void aDisabledPluginDropsTheTaskOfAnotherThread() {
        onPrimaryThread(false);
        when(plugin.isEnabled()).thenReturn(false);

        mainThread(false).run(task);
        mainThread(false).runNextTick(task);
        mainThread(true).run(task);

        assertEquals(0, runs.get());
        verifyNoInteractions(scheduler, foliaScheduler);
    }

    @Test
    void foliaRunsTheTaskInTheGlobalRegion() {
        onPrimaryThread(true);

        mainThread(true).run(task);

        assertEquals(0, runs.get());
        verify(foliaScheduler).runGlobal(task);
        verifyNoInteractions(scheduler);
    }

    private List<Runnable> scheduled(int count) {
        ArgumentCaptor<Runnable> tasks = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler, times(count)).runTask(eq(plugin), tasks.capture());
        return tasks.getAllValues();
    }

    private void onPrimaryThread(boolean primary) {
        bukkit.when(Bukkit::isPrimaryThread).thenReturn(primary);
    }

    private SpigotMainThread mainThread(boolean folia) {
        return new SpigotMainThread(plugin, foliaScheduler, folia);
    }
}
