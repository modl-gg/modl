package gg.modl.backend.settings.service;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class UnreadableSettingsNotice {
    private static final Logger NOTICE = LoggerFactory.getLogger(OperatorNotice.LOGGER_NAME);
    private static final Set<String> ANNOUNCED = ConcurrentHashMap.newKeySet();

    private UnreadableSettingsNotice() {
    }

    static boolean announceOnce(String key, String settingsName) {
        if (!ANNOUNCED.add(key)) {
            return false;
        }
        NOTICE.info("The stored {} settings cannot be read by this version of modl, so they show their defaults and "
            + "cannot be changed. Start the modl version that saved them, or restore a backup.", settingsName);
        return true;
    }
}
