package gg.modl.minecraft.paper;

import gg.modl.minecraft.spigot.LoginAdmission;
import gg.modl.minecraft.spigot.LoginDenial;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

public class LegacyLoginValidation extends gg.modl.minecraft.spigot.LegacyLoginValidation {
    public LegacyLoginValidation(LoginAdmission admission) {
        super(admission);
    }

    @Override
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerLogin(AsyncPlayerPreLoginEvent event) {
        LoginDenial denial = admission.admit(event.getUniqueId(), event.getName(),
                event.getLoginResult() == AsyncPlayerPreLoginEvent.Result.ALLOWED);
        if (denial == null) return;

        AsyncPlayerPreLoginEvent.Result result = denial.isRefusedByCheck()
                ? AsyncPlayerPreLoginEvent.Result.KICK_BANNED
                : AsyncPlayerPreLoginEvent.Result.KICK_OTHER;
        event.disallow(result, Colors.get(denial.getMessage()));
    }
}