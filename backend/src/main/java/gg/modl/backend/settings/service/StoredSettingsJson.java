package gg.modl.backend.settings.service;

import gg.modl.backend.database.JsonColumns;
import gg.modl.backend.settings.repository.SettingsRow;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;

public final class StoredSettingsJson {
    private static final Logger log = LoggerFactory.getLogger(StoredSettingsJson.class);
    private static final String NULL_DOCUMENT = "null document";

    private StoredSettingsJson() {
    }

    public static <T> Optional<T> read(JsonColumns jsonColumns, SettingsRow row, TypeReference<T> shape) {
        try {
            Optional<T> document = Optional.ofNullable(jsonColumns.read(row.dataJson(), shape));
            if (document.isEmpty()) {
                announceUnreadable(row.type(), NULL_DOCUMENT);
            }
            return document;
        } catch (JacksonException exception) {
            announceUnreadable(row.type(), exception.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private static void announceUnreadable(String type, String reason) {
        if (UnreadableSettingsNotice.announceOnce(type)) {
            log.warn("The stored {} settings are not valid JSON of the expected shape ({}), so they show their defaults",
                type, reason);
        }
    }
}
