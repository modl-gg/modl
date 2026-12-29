package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.staffmode.StaffModeCore;
import gg.modl.minecraft.modded.adapter.compat.EntityClicks;
import gg.modl.minecraft.modded.adapter.compat.Inventories;
import gg.modl.minecraft.modded.adapter.text.ModdedText;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

final class Interactions {
    private static final long HOTBAR_DEBOUNCE_TICKS = 4;

    private final PlayerGuards guards;
    private final FeaturesLocaleManager localeManager;
    private final Map<UUID, Long> lastHotbarAction = new ConcurrentHashMap<>();
    private long tick;

    Interactions(PlayerGuards guards, FeaturesLocaleManager localeManager) {
        this.guards = guards;
        this.localeManager = localeManager;
    }

    void tick() {
        tick++;
    }

    boolean allowsUseItem(ServerPlayer player, InteractionHand hand) {
        UUID uuid = player.getUUID();
        if (guards.isFrozen(uuid)) return false;
        if (!guards.inStaffMode(uuid)) return !guards.holdsBelongings(uuid);
        if (hand == InteractionHand.MAIN_HAND && !player.getMainHandItem().isEmpty()) hotbarAction(player);
        return false;
    }

    boolean allowsUseBlock(ServerPlayer player, Level level, InteractionHand hand, BlockPos pos) {
        UUID uuid = player.getUUID();
        if (guards.isFrozen(uuid)) return false;
        if (!guards.inStaffMode(uuid)) return !guards.holdsBelongings(uuid);
        if (hand != InteractionHand.MAIN_HAND) return false;
        if (!player.getMainHandItem().isEmpty()) {
            hotbarAction(player);
            return false;
        }
        StaffModeCore staffMode = guards.staffMode();
        if (!staffMode.isVanished(uuid) || !staffMode.hasStaffInventory(uuid)) return false;
        Container container = containerAt(level, pos);
        if (container != null) {
            List<ItemStack> contents = new ArrayList<>(container.getContainerSize());
            for (int slot = 0; slot < container.getContainerSize(); slot++) contents.add(container.getItem(slot));
            String name = level.getBlockState(pos).getBlock().getName().getString();
            ReadOnlyMenus.open(player, ModdedText.colored(localeManager.text(
                    "staff_mode.silent_container.block_title", mapOf("container", name))), contents);
        }
        return false;
    }

    static @Nullable Container containerAt(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest) {
            Container joined = ChestBlock.getContainer(chest, state, level, pos, true);
            if (joined != null) return joined;
        }
        return level.getBlockEntity(pos) instanceof Container container ? container : null;
    }

    boolean allowsUseEntity(ServerPlayer player, InteractionHand hand, Entity entity, boolean atPosition) {
        UUID uuid = player.getUUID();
        if (guards.isFrozen(uuid)) return false;
        if (!guards.inStaffMode(uuid)) return !guards.holdsBelongings(uuid);
        if (hand == InteractionHand.MAIN_HAND && EntityClicks.selects(atPosition) && entity instanceof ServerPlayer) {
            guards.staffMode().handleTargetSelect(uuid, Inventories.selectedSlot(player.getInventory()), entity.getUUID());
        }
        return false;
    }

    boolean allowsAttack(ServerPlayer player) {
        UUID uuid = player.getUUID();
        return !guards.isFrozen(uuid) && !guards.isRestricted(uuid);
    }

    boolean allowsBlockChange(ServerPlayer player) {
        UUID uuid = player.getUUID();
        return !guards.isFrozen(uuid) && !guards.isRestricted(uuid);
    }

    boolean allowsDamage(LivingEntity victim, DamageSource source) {
        if (victim instanceof ServerPlayer && guards.inStaffMode(victim.getUUID())) return false;
        @Nullable Entity attacker = source.getEntity();
        if (!(attacker instanceof ServerPlayer)) return true;
        UUID uuid = attacker.getUUID();
        return !guards.isFrozen(uuid) && !guards.inStaffMode(uuid);
    }

    void forget(UUID uuid) {
        lastHotbarAction.remove(uuid);
    }

    private void hotbarAction(ServerPlayer player) {
        UUID uuid = player.getUUID();
        Long last = lastHotbarAction.get(uuid);
        if (last != null && tick - last < HOTBAR_DEBOUNCE_TICKS) return;
        lastHotbarAction.put(uuid, tick);
        guards.staffMode().handleHotbarAction(uuid, Inventories.selectedSlot(player.getInventory()));
    }
}
