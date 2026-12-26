package gg.modl.minecraft.features.reporter;

import java.util.concurrent.CompletableFuture;

@FunctionalInterface
public interface TicketCreator {
    CompletableFuture<Void> createTicket(TicketRequest request);
}
