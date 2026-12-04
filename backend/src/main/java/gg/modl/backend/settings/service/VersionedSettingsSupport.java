package gg.modl.backend.settings.service;

import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SettingsType;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;

public final class VersionedSettingsSupport<T> {
    private final SettingsDocumentService documentService;
    private final String type;
    private final Function<Map<String, Object>, T> decoder;
    private final Consumer<Map<String, Object>> requireWritable;

    private VersionedSettingsSupport(
        SettingsDocumentService documentService,
        String type,
        Function<Map<String, Object>, T> decoder,
        Consumer<Map<String, Object>> requireWritable
    ) {
        this.documentService = documentService;
        this.type = type;
        this.decoder = decoder;
        this.requireWritable = requireWritable;
    }

    public static <T> VersionedSettingsSupport<T> of(
        SettingsDocumentService documentService,
        SettingsType type,
        Function<Map<String, Object>, T> decoder,
        Consumer<Map<String, Object>> requireWritable
    ) {
        return new VersionedSettingsSupport<>(documentService, type.id(), decoder, requireWritable);
    }

    public T get(Server server) {
        return state(server).data();
    }

    public VersionedSettings<T> state(Server server) {
        return envelope(documentService.getRawState(type));
    }

    public VersionedSettings<T> save(Server server, long expectedVersion, Map<String, Object> data) {
        return update(server, expectedVersion, current -> data);
    }

    public VersionedSettings<T> update(Server server, long expectedVersion, UnaryOperator<Map<String, Object>> change) {
        return envelope(documentService.updateExpecting(type, expectedVersion, overReadable(change)));
    }

    public VersionedSettings<T> revise(Server server, long expectedVersion, UnaryOperator<Map<String, Object>> change) {
        return envelope(documentService.reviseExpecting(type, expectedVersion, overReadable(change)));
    }

    public SettingsWrite<T> change(Server server, long expectedVersion, UnaryOperator<Map<String, Object>> change) {
        AtomicReference<T> before = new AtomicReference<>();
        VersionedSettings<T> after = update(server, expectedVersion, current -> {
            before.set(decoder.apply(new LinkedHashMap<>(current)));
            return change.apply(current);
        });
        return new SettingsWrite<>(before.get(), after);
    }

    public SettingsWrite<T> change(Server server, long expectedVersion, UnaryOperator<Map<String, Object>> change,
                                   Consumer<SettingsWrite<T>> inTheSameUnit) {
        return documentService.inOneUnit(() -> {
            SettingsWrite<T> write = change(server, expectedVersion, change);
            inTheSameUnit.accept(write);
            return write;
        });
    }

    public VersionedSettings<T> updateLatest(Server server, UnaryOperator<Map<String, Object>> change) {
        return envelope(documentService.updateLatest(type, overReadable(change)));
    }

    public void delete(Server server) {
        documentService.deleteState(type);
    }

    private UnaryOperator<Map<String, Object>> overReadable(UnaryOperator<Map<String, Object>> change) {
        return current -> {
            requireWritable.accept(current);
            return change.apply(current);
        };
    }

    private VersionedSettings<T> envelope(SettingsDocumentService.RawSettingsState raw) {
        return new VersionedSettings<>(decoder.apply(raw.data()), raw.version(), raw.updatedAt());
    }
}
