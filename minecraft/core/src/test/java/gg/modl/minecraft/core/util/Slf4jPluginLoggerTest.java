package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class Slf4jPluginLoggerTest {
    private final Logger logger = mock(Logger.class);

    @Test
    void anUntaggedLoggerPassesMessagesThrough() {
        Slf4jPluginLogger.untagged(logger).info("modl is running.");

        verify(logger).info("modl is running.");
    }

    @Test
    void aTaggedLoggerNamesItsSourceOnEveryLevel() {
        PluginLogger tagged = Slf4jPluginLogger.tagged(logger, "modl");
        IllegalStateException failure = new IllegalStateException("broken");

        tagged.info("info");
        tagged.warning("warning");
        tagged.severe("severe");
        tagged.debug("debug");
        tagged.warning("with cause", failure);

        verify(logger).info("[modl] info");
        verify(logger).warn("[modl] warning");
        verify(logger).error("[modl] severe");
        verify(logger).debug("[modl] debug");
        verify(logger).warn("[modl] with cause", failure);
    }
}
