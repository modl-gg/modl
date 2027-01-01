package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.features.staffmode.NameMention;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

public final class DeathMessages {
    private static final Component HIDDEN = Component.empty();

    private DeathMessages() {
    }

    public static Component shownFor(ServerPlayer victim, DamageSource source, Component message) {
        PlayerGuards guards = FeatureHooks.guards();
        if (guards == null) return message;
        return guards.staffMode().hidesDeathMessage(victim.getUUID(), killersOf(victim, source), namedIn(message))
                ? HIDDEN : message;
    }

    public static boolean isShown(Component message) {
        return message != HIDDEN;
    }

    static Predicate<String> namedIn(Component message) {
        Set<String> insertions = new HashSet<>();
        collectInsertions(message, insertions);
        return insertions.isEmpty() ? NameMention.in(message.getString()) : insertions::contains;
    }

    private static void collectInsertions(Component component, Set<String> insertions) {
        String insertion = component.getStyle().getInsertion();
        if (insertion != null) insertions.add(insertion);
        if (component.getContents() instanceof TranslatableContents translatable) {
            for (Object argument : translatable.getArgs()) {
                if (argument instanceof Component named) collectInsertions(named, insertions);
            }
        }
        for (Component sibling : component.getSiblings()) collectInsertions(sibling, insertions);
    }

    private static Set<UUID> killersOf(ServerPlayer victim, DamageSource source) {
        Set<UUID> killers = new HashSet<>();
        addPlayerBehind(source.getEntity(), killers);
        addPlayerBehind(victim.getKillCredit(), killers);
        return killers;
    }

    private static void addPlayerBehind(@Nullable Entity attacker, Set<UUID> killers) {
        if (attacker == null) return;
        killers.add(attacker.getUUID());
        if (!(attacker instanceof OwnableEntity pet)) return;
        LivingEntity owner = pet.getOwner();
        if (owner != null) killers.add(owner.getUUID());
    }
}
