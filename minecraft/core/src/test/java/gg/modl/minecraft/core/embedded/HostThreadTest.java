package gg.modl.minecraft.core.embedded;

import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertNull;

class HostThreadTest {
    @Test
    void theThreadInheritsNothingFromThePanelThatHandsItWork() throws Exception {
        InheritableThreadLocal<String> inherited = new InheritableThreadLocal<>();
        ExecutorService host = HostThread.start("modl-test-host");
        try {
            inherited.set("panel");

            assertNull(host.submit(inherited::get).get(10, TimeUnit.SECONDS));
        } finally {
            inherited.remove();
            host.shutdownNow();
        }
    }
}
