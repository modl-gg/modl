package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.util.PluginLogger;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class UpdateNotices {
    private final PluginLogger logger;
    private final Set<String> announced = ConcurrentHashMap.newKeySet();

    UpdateNotices(PluginLogger logger) {
        this.logger = logger;
    }

    void infoOnce(String line) {
        if (announced.add(line)) logger.info(line);
    }

    void warnOnce(String line) {
        warnOnce(line, line);
    }

    void warnOnce(String subject, String line) {
        if (announced.add(subject)) logger.warning(line);
    }
}
