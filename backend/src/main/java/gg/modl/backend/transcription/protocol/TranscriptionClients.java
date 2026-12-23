package gg.modl.backend.transcription.protocol;

import gg.modl.backend.transcription.provider.TranscriptionProtocol;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class TranscriptionClients {
    private final Map<TranscriptionProtocol, TranscriptionClient> clients;

    public TranscriptionClients(List<TranscriptionClient> clients) {
        Map<TranscriptionProtocol, TranscriptionClient> byProtocol = new EnumMap<>(TranscriptionProtocol.class);
        clients.forEach(client -> byProtocol.put(client.protocol(), client));
        for (TranscriptionProtocol protocol : TranscriptionProtocol.values()) {
            if (!byProtocol.containsKey(protocol)) {
                throw new IllegalStateException("No transcription client for " + protocol);
            }
        }
        this.clients = Map.copyOf(byProtocol);
    }

    public TranscriptionClient forProtocol(TranscriptionProtocol protocol) {
        TranscriptionClient client = clients.get(protocol);
        if (client == null) {
            throw new IllegalStateException("No transcription client for " + protocol);
        }
        return client;
    }
}
