package gg.modl.backend.ai.catalog;

import gg.modl.backend.ai.model.AiConnection;
import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiModelInfo;
import gg.modl.backend.ai.model.AiModelListing;
import gg.modl.backend.ai.model.AiModelMetadata;
import gg.modl.backend.ai.protocol.AiProtocolClients;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class AiModelCatalogService implements AiModelMetadata {
    private static final Duration FETCH_DEADLINE = Duration.ofSeconds(20);

    private final AiProtocolClients clients;
    private final ModelListings listings;

    public AiModelCatalogService(AiProtocolClients clients, Clock clock) {
        this.clients = clients;
        this.listings = new ModelListings(clock);
    }

    public AiModelCatalog list(AiConnection connection, boolean refresh) {
        return listings.list(connection.credentialFingerprint(), refresh, () -> fetch(connection));
    }

    @Override
    public Optional<AiModelInfo> cached(AiConnection connection) {
        String configured = connection.model();
        if (configured == null) {
            return Optional.empty();
        }
        return listings.cached(connection.credentialFingerprint()).flatMap(listed -> ListedModels.find(listed.models(), configured));
    }

    private AiModelListing fetch(AiConnection connection) {
        AiModelListing listing = clients.forProtocol(connection.provider().protocol())
            .listModels(connection, AiDeadline.after(FETCH_DEADLINE));
        return new AiModelListing(listing.models().stream().map(ChatModelFilter::classify).toList(), listing.failure(),
            listing.complete());
    }
}
