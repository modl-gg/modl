package gg.modl.minecraft.core.menu.punishment;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import gg.modl.minecraft.api.Evidence;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.TextCut;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.menu.item.CirrusText;
import gg.modl.minecraft.core.menu.item.MenuItems;
import gg.modl.minecraft.core.menu.item.MenuSlots;
import gg.modl.minecraft.core.staff.action.StaffRequirement;
import gg.modl.minecraft.core.staff.action.StaffRequirements;

import gg.modl.minecraft.core.text.ChatText;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

import static gg.modl.minecraft.core.util.Java8Collections.listOf;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class PunishmentModifyItemFactory {
    private static final String KEY = "menus.modify_punishment.";
    private static final String NO_PERMISSION = "menus.common.no_permission";
    private static final int MAX_LISTED_ENTRIES = 5, MAX_EVIDENCE_LENGTH = 40;
    private static final List<Integer> TYPE_OPTION_SLOTS =
            listOf(MenuSlots.MODIFY_FIRST_TYPE_OPTION, MenuSlots.MODIFY_SECOND_TYPE_OPTION);

    private final Punishment punishment;

    public PunishmentModifyItemFactory(Punishment punishment) {
        this.punishment = punishment;
    }

    public List<CirrusItem> itemsFor(Predicate<StaffRequirement> allows) {
        List<CirrusItem> items = new ArrayList<>();
        items.add(addNote(allows.test(StaffRequirements.ADD_PUNISHMENT_NOTE)));
        items.add(evidence(allows.test(StaffRequirements.MANAGE_PUNISHMENT_EVIDENCE)));
        items.add(pardon(allows.test(StaffRequirements.PARDON_PUNISHMENT)));
        items.add(duration(allows));
        items.add(linkedTickets(allows));
        List<CirrusItem> typeOptions = typeOptions(allows.test(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS));
        for (int index = 0; index < typeOptions.size(); index++) {
            items.add(typeOptions.get(index).slot(TYPE_OPTION_SLOTS.get(index)));
        }
        return items;
    }

    private List<CirrusItem> typeOptions(boolean canChangeOptions) {
        if (punishment.isBanType()) return listOf(statWipe(canChangeOptions), altBlock(canChangeOptions));
        Boolean voiceChoice = punishment.getVoiceChoice();
        if (voiceChoice != null) return listOf(voiceMute(voiceChoice, canChangeOptions));
        return Collections.emptyList();
    }

    private CirrusItem addNote(boolean canModify) {
        LocaleManager locale = PluginServices.locale();
        if (canModify) {
            return item(locale, CirrusItemType.OAK_SIGN, KEY + "add_note.name",
                    locale.textLines(KEY + "add_note.lore"))
                    .slot(MenuSlots.MODIFY_ADD_NOTE).actionHandler("addNote");
        }
        return item(locale, CirrusItemType.OAK_SIGN, KEY + "add_note.name_locked",
                listOf(locale.text(NO_PERMISSION)))
                .slot(MenuSlots.MODIFY_ADD_NOTE);
    }

    private CirrusItem evidence(boolean canModify) {
        LocaleManager locale = PluginServices.locale();
        List<ChatText> evidenceLore = new ArrayList<>();
        List<Evidence> evidenceList = punishment.getEvidence();
        if (evidenceList.isEmpty()) {
            evidenceLore.add(locale.text(KEY + "evidence.none"));
        } else {
            evidenceLore.add(locale.text(KEY + "evidence.header", mapOf("count", String.valueOf(evidenceList.size()))));
            for (int i = 0; i < Math.min(evidenceList.size(), MAX_LISTED_ENTRIES); i++) {
                String display = TextCut.cutWithEllipsis(evidenceList.get(i).getDisplayText(), MAX_EVIDENCE_LENGTH);
                evidenceLore.add(locale.text(KEY + "evidence.entry", mapOf("evidence", display)));
            }
            if (evidenceList.size() > MAX_LISTED_ENTRIES)
                evidenceLore.add(locale.text(KEY + "evidence.more",
                        mapOf("count", String.valueOf(evidenceList.size() - MAX_LISTED_ENTRIES))));
        }

        CirrusItemType itemType = evidenceList.isEmpty() ? CirrusItemType.ARROW : CirrusItemType.SPECTRAL_ARROW;
        evidenceLore.add(ChatText.empty());

        if (canModify) {
            evidenceLore.add(locale.text(KEY + "evidence.left_click_add"));
            if (!evidenceList.isEmpty())
                evidenceLore.add(locale.text(KEY + "evidence.right_click_view"));

            return item(locale, itemType, KEY + "evidence.name", evidenceLore)
                    .slot(MenuSlots.MODIFY_EVIDENCE).actionHandler("evidence");
        }

        evidenceLore.add(locale.text("menus.common.no_permission_modify"));
        return item(locale, itemType, KEY + "evidence.name_locked", evidenceLore).slot(MenuSlots.MODIFY_EVIDENCE);
    }

    private CirrusItem pardon(boolean canModify) {
        LocaleManager locale = PluginServices.locale();
        if (canModify) {
            return item(locale, CirrusItemType.GOLDEN_APPLE, KEY + "pardon.name",
                    locale.textLines(KEY + "pardon.lore"))
                    .slot(MenuSlots.MODIFY_PARDON).actionHandler("pardon");
        }
        return item(locale, CirrusItemType.GOLDEN_APPLE, KEY + "pardon.name_locked",
                listOf(locale.text(NO_PERMISSION)))
                .slot(MenuSlots.MODIFY_PARDON);
    }

    private CirrusItem duration(Predicate<StaffRequirement> allows) {
        LocaleManager locale = PluginServices.locale();
        ChatText current = locale.text(KEY + "duration.current",
                mapOf("duration", MenuItems.formatDuration(punishment.getEffectiveDuration())));
        if (!allows.test(StaffRequirements.CHANGE_PUNISHMENT_DURATION)) return lockedDuration(locale, current, NO_PERMISSION);
        long now = System.currentTimeMillis();
        if (punishment.hasEnded(now)) return lockedDuration(locale, current, KEY + "duration.ended");
        boolean mayShorten = StaffRequirements.allowsShortening(allows);
        if (!mayShorten && punishment.endsEarlierWith(Long.MAX_VALUE, now)) {
            return lockedDuration(locale, current, KEY + "duration.needs_pardon");
        }
        List<ChatText> lore = MenuItems.loreSections(listOf(current),
                mayShorten ? Collections.<ChatText>emptyList() : listOf(locale.text(KEY + "duration.lengthen_only")));
        return item(locale, CirrusItemType.ANVIL, KEY + "duration.name", lore)
                .slot(MenuSlots.MODIFY_DURATION).actionHandler("changeDuration");
    }

    private CirrusItem lockedDuration(LocaleManager locale, ChatText current, String reasonKey) {
        return item(locale, CirrusItemType.ANVIL, KEY + "duration.name_locked",
                MenuItems.loreSections(listOf(current), listOf(locale.text(reasonKey))))
                .slot(MenuSlots.MODIFY_DURATION);
    }

    private CirrusItem linkedTickets(Predicate<StaffRequirement> allows) {
        LocaleManager locale = PluginServices.locale();
        if (!allows.test(StaffRequirements.VIEW_TICKETS)) {
            return item(locale, CirrusItemType.ENDER_EYE, KEY + "linked_tickets.name_locked",
                    listOf(locale.text(NO_PERMISSION)))
                    .slot(MenuSlots.MODIFY_LINKED_TICKETS);
        }
        boolean canModify = allows.test(StaffRequirements.LINK_PUNISHMENT_TICKETS);
        List<String> ticketIds = punishment.getAttachedTicketIds();
        List<ChatText> ticketLore = new ArrayList<>();
        if (ticketIds.isEmpty()) {
            ticketLore.add(locale.text(KEY + "linked_tickets.none"));
        } else {
            ticketLore.add(locale.text(KEY + "linked_tickets.header", mapOf("count", String.valueOf(ticketIds.size()))));
            for (int i = 0; i < Math.min(ticketIds.size(), MAX_LISTED_ENTRIES); i++) {
                ticketLore.add(locale.text(KEY + "linked_tickets.entry", mapOf("ticket", String.valueOf(ticketIds.get(i)))));
            }
            if (ticketIds.size() > MAX_LISTED_ENTRIES)
                ticketLore.add(locale.text(KEY + "linked_tickets.more",
                        mapOf("count", String.valueOf(ticketIds.size() - MAX_LISTED_ENTRIES))));
        }
        ticketLore.add(ChatText.empty());
        ticketLore.add(locale.text(KEY + "linked_tickets.left_click_view"));
        if (canModify)
            ticketLore.add(locale.text(KEY + "linked_tickets.right_click_link"));

        return item(locale, CirrusItemType.ENDER_EYE, KEY + "linked_tickets.name", ticketLore)
                .slot(MenuSlots.MODIFY_LINKED_TICKETS).actionHandler("linkedTickets");
    }

    private CirrusItem statWipe(boolean canModify) {
        boolean statWipe = punishment.isWipeAfterExpiry();
        CirrusItemType itemType = statWipe ? CirrusItemType.EXPERIENCE_BOTTLE : CirrusItemType.GLASS_BOTTLE;
        CirrusItem item = optionToggle(KEY + "stat_wipe.", statWipe, itemType, canModify);
        return canModify ? item.actionHandler("toggleStatWipe") : item;
    }

    private CirrusItem altBlock(boolean canModify) {
        boolean altBlock = Boolean.TRUE.equals(punishment.getDataMap().get("altBlocking"));
        CirrusItemType itemType = altBlock ? CirrusItemType.TORCH : CirrusItemType.REDSTONE_TORCH;
        CirrusItem item = optionToggle(KEY + "alt_block.", altBlock, itemType, canModify);
        return canModify ? item.actionHandler("toggleAltBlock") : item;
    }

    private CirrusItem voiceMute(boolean voiceMute, boolean canModify) {
        CirrusItemType itemType = voiceMute ? CirrusItemType.REDSTONE : CirrusItemType.GRAY_DYE;
        CirrusItem item = optionToggle(KEY + "voice_mute.", voiceMute, itemType, canModify);
        return canModify ? item.actionHandler("toggleVoiceMute") : item;
    }

    private CirrusItem optionToggle(String optionKey, boolean enabled, CirrusItemType itemType, boolean canModify) {
        LocaleManager locale = PluginServices.locale();
        ChatText current = locale.text(KEY + "current_state",
                mapOf("state", locale.text(enabled ? "menus.common.enabled" : "menus.common.disabled")));
        if (canModify) {
            ChatText action = locale.text(optionKey + (enabled ? "disable_lore" : "enable_lore"));
            return item(locale, itemType, optionKey + "name", listOf(action, ChatText.empty(), current));
        }
        return item(locale, itemType, optionKey + "name_locked", listOf(current, ChatText.empty(), locale.text(NO_PERMISSION)));
    }

    private static CirrusItem item(LocaleManager locale, CirrusItemType type, String nameKey, List<ChatText> lore) {
        return CirrusItem.of(type, CirrusText.element(locale.text(nameKey)), MenuItems.lore(lore));
    }
}
