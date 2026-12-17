package gg.modl.backend.database.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.net.URLClassLoader;
import java.time.Duration;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class RetainedLocksTest {
    private static final int CYCLES = 5;
    private static final Duration THREAD_EXIT = Duration.ofSeconds(5);

    @Test
    void forgettingTheLastHolderStopsTheKeeperThreadAndCyclesNeverAccumulateThreads() throws Exception {
        Set<Thread> before = keeperThreads();
        try (URLClassLoader loader = IsolatedLoaders.create()) {
            Method retain = method(loader, "retain");
            Method forget = method(loader, "forget");
            for (int cycle = 0; cycle < CYCLES; cycle++) {
                Object holder = new Object();
                IsolatedLoaders.call(loader, () -> retain.invoke(null, holder));
                assertEquals(1, newKeepers(before).size());

                IsolatedLoaders.call(loader, () -> forget.invoke(null, holder));
                for (Thread keeper : newKeepers(before)) {
                    keeper.join(THREAD_EXIT.toMillis());
                    assertFalse(keeper.isAlive(), "the keeper thread outlived its last retained lock");
                }
            }
        }
        assertTrue(newKeepers(before).isEmpty());
    }

    private static Method method(ClassLoader loader, String name) throws ReflectiveOperationException {
        Method method = Class.forName(RetainedLocks.class.getName(), true, loader).getDeclaredMethod(name, Object.class);
        method.setAccessible(true);
        return method;
    }

    private static Set<Thread> newKeepers(Set<Thread> before) {
        Set<Thread> keepers = keeperThreads();
        keepers.removeAll(before);
        return keepers;
    }

    private static Set<Thread> keeperThreads() {
        return Thread.getAllStackTraces().keySet().stream()
            .filter(thread -> thread.isAlive() && RetainedLocks.KEEPER_THREAD.equals(thread.getName()))
            .collect(Collectors.toSet());
    }
}
