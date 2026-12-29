package gg.modl.minecraft.core.menu.base;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;

import gg.modl.minecraft.core.menu.item.MenuSlots;
import gg.modl.minecraft.core.staff.action.StaffRequirement;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import lombok.Getter;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class StaffTabItems {
    private static final String TAB_KEY_PREFIX = "menus.staff_tabs.";

    private StaffTabItems() {}

    public enum StaffTab {
        ONLINE_PLAYERS("openOnlinePlayers"),
        REPORTS("openReports"),
        PUNISHMENTS("openPunishments"),
        TICKETS("openTickets"),
        PANEL("openPanel"),
        SETTINGS("openSettings");

        @Getter private final String action;

        StaffTab(String action) {
            this.action = action;
        }
    }

    public static Map<Integer, CirrusItem> create(boolean compact, Predicate<StaffRequirement> allows) {
        Map<Integer, CirrusItem> items = new HashMap<>();

        put(items, compact ? MenuSlots.COMPACT_STAFF_ONLINE : MenuSlots.STAFF_ONLINE_PLAYERS,
                CirrusItemType.PLAYER_HEAD, "online_players", StaffTab.ONLINE_PLAYERS, compact);
        boolean viewsTickets = allows.test(StaffRequirements.VIEW_TICKETS);
        if (viewsTickets) {
            put(items, compact ? MenuSlots.COMPACT_STAFF_REPORTS : MenuSlots.STAFF_REPORTS,
                    CirrusItemType.ENDER_EYE, "reports", StaffTab.REPORTS, compact);
        }
        if (allows.test(StaffRequirements.VIEW_PLAYERS)) {
            put(items, compact ? MenuSlots.COMPACT_STAFF_PUNISHMENTS : MenuSlots.STAFF_PUNISHMENTS,
                    CirrusItemType.IRON_SWORD, "punishments", StaffTab.PUNISHMENTS, compact);
        }
        if (viewsTickets) {
            put(items, compact ? MenuSlots.COMPACT_STAFF_TICKETS : MenuSlots.STAFF_TICKETS,
                    CirrusItemType.PAPER, "tickets", StaffTab.TICKETS, compact);
        }
        put(items, compact ? MenuSlots.COMPACT_STAFF_PANEL : MenuSlots.STAFF_PANEL_LINK,
                CirrusItemType.COMPASS, "panel", StaffTab.PANEL, compact);
        put(items, compact ? MenuSlots.COMPACT_STAFF_SETTINGS : MenuSlots.STAFF_SETTINGS,
                CirrusItemType.COMMAND_BLOCK, "settings", StaffTab.SETTINGS, compact);

        return items;
    }

    private static void put(Map<Integer, CirrusItem> items, int slot, CirrusItemType type, String key,
                            StaffTab tab, boolean compact) {
        items.put(slot, TabItem.create(type, TAB_KEY_PREFIX + key, compact, mapOf()).actionHandler(tab.getAction()));
    }
}
