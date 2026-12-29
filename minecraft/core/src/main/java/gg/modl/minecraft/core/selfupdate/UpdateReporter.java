package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.plugin.PluginUpdateReport;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

final class UpdateReporter {
    private final PluginLogger logger;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private volatile PluginUpdateReport current;

    UpdateReporter(PluginUpdateReport first, PluginLogger logger) {
        this.current = first;
        this.logger = logger;
    }

    PluginUpdateReport current() {
        return current;
    }

    void report(PluginUpdateReport next) {
        if (next.equals(current)) return;
        current = next;
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (RuntimeException failure) {
                logger.warning("modl could not pass on its update state", failure);
            }
        }
    }

    Runnable onChanged(Runnable listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }
}
