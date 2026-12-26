package gg.modl.minecraft.features.reporter;

import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.CreateTicketResponse;
import gg.modl.minecraft.core.util.Java8Collections;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Throwables;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class BackendTicketCreator implements TicketCreator {
    private final PluginLogger logger;
    private final Supplier<ModlHttpClient> httpClient;

    public static TicketCreator standalone(PluginLogger logger, Supplier<ModlHttpClient> httpClient) {
        return new BackendTicketCreator(logger, httpClient);
    }

    @Override
    public CompletableFuture<Void> createTicket(TicketRequest request) {
        return requested(request)
                .whenComplete((response, failure) -> {
                    if (failure != null) {
                        logger.warning("[anticheat] Error creating report ticket: "
                                + Throwables.describe(Throwables.rootCause(failure)));
                    }
                })
                .thenAccept(this::requireCreated);
    }

    private CompletableFuture<CreateTicketResponse> requested(TicketRequest request) {
        try {
            return httpClient.get().createTicket(request.toCreateTicketRequest());
        } catch (RuntimeException | LinkageError notSent) {
            return Java8Collections.failedFuture(notSent);
        }
    }

    private void requireCreated(CreateTicketResponse response) {
        if (!response.isSuccess()) {
            logger.warning("[anticheat] Failed to create report ticket: " + response.getMessage());
            throw new IllegalStateException("the panel did not create the report ticket");
        }
        logger.info("[anticheat] Report ticket created: " + response.getTicketId());
    }
}
