package gg.modl.backend.settings.service;

import gg.modl.backend.database.JsonColumns;
import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.database.failure.StaleClientVersionException;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.repository.SettingsRepository;
import gg.modl.backend.settings.repository.SettingsRow;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;

@Service
@RequiredArgsConstructor
public class SettingsDocumentService {
    private static final TypeReference<Map<String, Object>> DOCUMENT = new TypeReference<>() {
    };
    private static final long ABSENT_VERSION = 0L;
    private static final String STALE_VERSION_MESSAGE = "Settings were modified by another user. Reload and retry.";

    private final SettingsRepository settingsRepository;
    private final UnitOfWork unitOfWork;
    private final JsonColumns jsonColumns;

    public RawSettingsState getRawState(String type) {
        return settingsRepository.find(type).map(this::toRawState).orElseGet(RawSettingsState::absent);
    }

    public RawSettingsState updateExpecting(String type, long clientVersion, UnaryOperator<Map<String, Object>> change) {
        return writeExpecting(type, clientVersion, change, UnchangedDocument.KEEP_VERSION);
    }

    public RawSettingsState reviseExpecting(String type, long clientVersion, UnaryOperator<Map<String, Object>> change) {
        return writeExpecting(type, clientVersion, change, UnchangedDocument.NEW_VERSION);
    }

    private RawSettingsState writeExpecting(String type, long clientVersion, UnaryOperator<Map<String, Object>> change,
                                            UnchangedDocument unchanged) {
        return unitOfWork.write(() -> {
            RawSettingsState current = requireVersion(getRawState(type), clientVersion);
            return write(type, readable(type, current), change, unchanged).orElseThrow(() -> stale(getRawState(type).version()));
        });
    }

    public void requireVersion(SettingsType type, long clientVersion) {
        requireVersion(getRawState(type.id()), clientVersion);
    }

    public <T> T inOneUnit(Supplier<T> writes) {
        return unitOfWork.write(writes);
    }

    public RawSettingsState updateLatest(String type, UnaryOperator<Map<String, Object>> change) {
        return unitOfWork.write(() -> updateFrom(type, readable(type, getRawState(type)), change));
    }

    public RawSettingsState updateFrom(String type, RawSettingsState read, UnaryOperator<Map<String, Object>> change) {
        return write(type, read, change, UnchangedDocument.KEEP_VERSION)
            .orElseThrow(() -> new ConcurrentUpdateException("The " + type + " settings changed while they were being updated"));
    }

    public void deleteState(String type) {
        unitOfWork.write(() -> {
            settingsRepository.delete(type);
        });
    }

    private Optional<RawSettingsState> write(String type, RawSettingsState current, UnaryOperator<Map<String, Object>> change,
                                             UnchangedDocument unchanged) {
        String json = jsonColumns.write(change.apply(new LinkedHashMap<>(current.data())));
        if (unchanged == UnchangedDocument.KEEP_VERSION && current.exists() && jsonColumns.readMap(json).equals(current.data())) {
            return Optional.of(current);
        }
        boolean written = current.exists()
            ? settingsRepository.updateIfVersion(type, current.version(), json)
            : settingsRepository.insertIfAbsent(type, json);
        return written ? Optional.of(getRawState(type)) : Optional.empty();
    }

    private RawSettingsState toRawState(SettingsRow row) {
        return StoredSettingsJson.read(jsonColumns, row, DOCUMENT)
            .map(data -> new RawSettingsState(data, row.version(), row.updatedAt(), true, true))
            .orElseGet(() -> new RawSettingsState(new LinkedHashMap<>(), row.version(), row.updatedAt(), true, false));
    }

    private static RawSettingsState readable(String type, RawSettingsState state) {
        if (!state.readable()) {
            throw new UnreadableSettingsException(type);
        }
        return state;
    }

    private static RawSettingsState requireVersion(RawSettingsState current, long clientVersion) {
        if (current.version() != clientVersion) {
            throw stale(current.version());
        }
        return current;
    }

    private static StaleClientVersionException stale(long currentVersion) {
        return new StaleClientVersionException(STALE_VERSION_MESSAGE, currentVersion);
    }

    private enum UnchangedDocument {
        KEEP_VERSION,
        NEW_VERSION
    }

    public record RawSettingsState(Map<String, Object> data, long version, @Nullable Instant updatedAt, boolean exists,
                                   boolean readable) {
        public RawSettingsState(Map<String, Object> data, long version, @Nullable Instant updatedAt, boolean exists) {
            this(data, version, updatedAt, exists, true);
        }

        static RawSettingsState absent() {
            return new RawSettingsState(new LinkedHashMap<>(), ABSENT_VERSION, null, false);
        }
    }
}
