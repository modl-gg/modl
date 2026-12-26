package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.features.freeze.FreezeCore;
import gg.modl.minecraft.features.staffmode.StaffModeCore;

import java.util.UUID;

final class PlayerGuards implements InventoryLocks {
    private final FreezeCore freeze;
    private final StaffModeCore staffMode;
    private final Visibility visibility;

    PlayerGuards(FreezeCore freeze, StaffModeCore staffMode, Visibility visibility) {
        this.freeze = freeze;
        this.staffMode = staffMode;
        this.visibility = visibility;
    }

    boolean isFrozen(UUID uuid) {
        return freeze.isFrozen(uuid);
    }

    boolean inStaffMode(UUID uuid) {
        return staffMode.isInStaffMode(uuid);
    }

    boolean holdsBelongings(UUID uuid) {
        return staffMode.holdsBelongings(uuid);
    }

    boolean isRestricted(UUID uuid) {
        return staffMode.isRestricted(uuid);
    }

    @Override
    public boolean locksInventory(UUID uuid) {
        return staffMode.locksInventory(uuid);
    }

    @Override
    public boolean locksDrops(UUID uuid) {
        return freeze.isFrozen(uuid) || staffMode.holdsBelongings(uuid);
    }

    boolean isVanished(UUID uuid) {
        return staffMode.isVanished(uuid);
    }

    boolean arrivesVanished(UUID uuid) {
        return staffMode.arrivesVanished(uuid);
    }

    boolean hiddenOnArrival(UUID viewer, UUID arriving) {
        return !viewer.equals(arriving) && staffMode.arrivesVanished(arriving) && !staffMode.isInStaffMode(viewer);
    }

    boolean announcesAdvancements(UUID uuid) {
        return staffMode.announcesAdvancements(uuid);
    }

    boolean hides(UUID viewer, UUID entity) {
        return visibility.hides(viewer, entity);
    }

    boolean hidesFromList(UUID viewer, UUID listed) {
        return hides(viewer, listed) || hiddenOnArrival(viewer, listed);
    }

    boolean isUnlistedForAnyone(UUID listed) {
        return visibility.isHiddenFromAnyone(listed) || staffMode.arrivesVanished(listed);
    }

    StaffModeCore staffMode() {
        return staffMode;
    }

    FreezeCore freeze() {
        return freeze;
    }
}
