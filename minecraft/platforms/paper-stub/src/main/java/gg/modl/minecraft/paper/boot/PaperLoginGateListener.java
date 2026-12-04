package gg.modl.minecraft.paper.boot;

import gg.modl.minecraft.core.boot.LoginGate;
import gg.modl.minecraft.paper.Colors;
import gg.modl.minecraft.spigot.boot.SpigotLoginGateListener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

public final class PaperLoginGateListener extends SpigotLoginGateListener {
    private final LoginGate gate;

    public PaperLoginGateListener(LoginGate gate) {
        super(gate);
        this.gate = gate;
    }

    @Override
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAsyncPlayerPreLogin(AsyncPlayerPreLoginEvent event) {
        if (gate.isOpen()) return;
        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Colors.get(gate.deniedMessage()));
    }
}
