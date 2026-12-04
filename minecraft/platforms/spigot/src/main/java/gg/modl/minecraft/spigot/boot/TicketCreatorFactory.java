package gg.modl.minecraft.spigot.boot;

import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.features.reporter.TicketCreator;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.function.Supplier;

public final class TicketCreatorFactory {

    private TicketCreatorFactory() {}

    public static TicketCreator standalone(JavaPlugin plugin, Supplier<ModlHttpClient> httpClientSupplier) {
        return report -> {
            httpClientSupplier.get().createTicket(report.toCreateTicketRequest()).thenAccept(response -> {
                if (response.isSuccess()) {
                    plugin.getLogger().info("[anticheat] Report ticket created: " + response.getTicketId());
                } else {
                    plugin.getLogger().warning("[anticheat] Failed to create report ticket: " + response.getMessage());
                }
            }).exceptionally(throwable -> {
                plugin.getLogger().warning("[anticheat] Error creating report ticket: " + throwable.getMessage());
                return null;
            });
        };
    }
}
