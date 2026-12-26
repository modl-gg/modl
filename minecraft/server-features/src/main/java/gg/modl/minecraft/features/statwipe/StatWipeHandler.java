package gg.modl.minecraft.features.statwipe;

import gg.modl.minecraft.api.PlayerNames;
import gg.modl.minecraft.api.PunishmentIds;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.core.util.PluginLogger;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@RequiredArgsConstructor
public class StatWipeHandler {
    private static final String PLAYER_PLACEHOLDER = "{player}";
    private static final String UUID_PLACEHOLDER = "{uuid}";

    private final PluginLogger logger;
    private final ServerFeaturesConfig config;
    private final FeaturePlayerProvider playerProvider;
    private final StatWipeLedger ledger = new StatWipeLedger();

    public List<String> commands() {
        return Collections.unmodifiableList(new ArrayList<>(config.getStatWipeCommands()));
    }

    public boolean accepts(String username, @Nullable String punishmentId) {
        if (!PlayerNames.isValid(username)) {
            logger.warning("Refused a stat wipe: the player name is not safe to put in a console command");
            return false;
        }
        if (!PunishmentIds.isWellFormed(punishmentId)) {
            logger.warning("Refused a stat wipe with an invalid punishment id");
            return false;
        }
        return true;
    }

    public boolean execute(String username, UUID uuid, String punishmentId) {
        if (!accepts(username, punishmentId)) return false;
        List<String> commands = config.getStatWipeCommands();

        if (commands.isEmpty()) {
            logger.debug("[stat-wipe] stat-wipe-commands is empty, so this server has nothing to wipe for " + username
                    + " (punishment: " + punishmentId + ")");
            return true;
        }

        Set<String> alreadySucceeded = ledger.succeededCommands(punishmentId);
        if (alreadySucceeded.containsAll(commands)) {
            logger.debug("[stat-wipe] The stat wipe for " + username + " (punishment: " + punishmentId
                    + ") already ran on this server; acknowledging it again");
            return true;
        }

        boolean allSuccess = true;
        int dispatched = 0;
        for (String template : commands) {
            if (alreadySucceeded.contains(template)) continue;
            String command = template
                    .replace(PLAYER_PLACEHOLDER, username)
                    .replace(UUID_PLACEHOLDER, uuid.toString());
            if (dispatch(template, command)) {
                ledger.recordSuccess(punishmentId, template);
                dispatched++;
            } else {
                allSuccess = false;
            }
        }

        if (allSuccess) {
            logger.info("Executed " + dispatched + " stat-wipe command(s) for " + username
                    + " (punishment: " + punishmentId + ")");
        }
        return allSuccess;
    }

    private boolean dispatch(String template, String command) {
        if (config.isDebug()) {
            logger.info("Dispatching command: " + command);
        }
        try {
            if (playerProvider.dispatchConsoleCommand(command)) return true;
            logger.warning("Stat-wipe command '" + template
                    + "' is unknown or was refused; check stat-wipe-commands in server-features.yml");
            return false;
        } catch (Exception e) {
            logger.severe("Failed to execute command '" + command + "': " + e.getMessage());
            return false;
        }
    }
}
