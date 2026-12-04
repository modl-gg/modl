package gg.modl.minecraft.core.impl.commands.staff.punishments;

import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.command.CommandActor;
import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.ConsumeRemaining;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.command.RequiresPermission;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.util.Permissions;
import gg.modl.minecraft.core.staff.action.AuthorizedStaff;

import java.util.Set;
import static gg.modl.minecraft.core.util.Java8Collections.setOf;

@Command("kick")
public class KickCommand extends AbstractManualPunishmentCommand {
    public KickCommand(HttpClientHolder httpClientHolder, Platform platform, Cache cache, LocaleManager localeManager,
                       PlayerTargets targets) {
        super(httpClientHolder, platform, cache, localeManager, targets);
    }

    @Override protected int getOrdinal() { return PunishmentTypeClassifier.ORDINAL_KICK; }
    @Override protected String getTypeName() { return "kick"; }
    @Override protected long getDefaultDuration() { return 0; }
    @Override protected Set<Flag> getSupportedFlags() { return setOf(); }
    @Override protected boolean requiresOnlinePlayer() { return true; }

    @RequiresPermission(Permissions.PUNISHMENT_APPLY_KICK)
    public void kick(CommandActor actor, AuthorizedStaff issuer, @Named("target") PlayerName target,
                    @Optional @ConsumeRemaining @Nullable String args) {
        executePunishment(actor, issuer, target, args);
    }
}
