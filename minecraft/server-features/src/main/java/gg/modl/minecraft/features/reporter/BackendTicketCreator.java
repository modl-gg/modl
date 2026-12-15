package gg.modl.minecraft.features.reporter;

import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.core.util.PluginLogger;

import java.util.function.Supplier;

public final class BackendTicketCreator {

    private BackendTicketCreator() {}

    public static TicketCreator standalone(PluginLogger logger, Supplier<ModlHttpClient> httpClientSupplier) {
        return report -> {
            httpClientSupplier.get().createTicket(report.toCreateTicketRequest()).thenAccept(response -> {
                if (response.isSuccess()) {
                    logger.info("[anticheat] Report ticket created: " + response.getTicketId());
                } else {
                    logger.warning("[anticheat] Failed to create report ticket: " + response.getMessage());
                }
            }).exceptionally(throwable -> {
                logger.warning("[anticheat] Error creating report ticket: " + throwable.getMessage());
                return null;
            });
        };
    }
}
