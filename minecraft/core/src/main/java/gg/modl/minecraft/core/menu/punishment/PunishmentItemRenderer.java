package gg.modl.minecraft.core.menu.punishment;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.Note;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.menu.item.CirrusText;
import gg.modl.minecraft.core.menu.item.MenuItems;
import gg.modl.minecraft.core.punishment.ModificationLines;
import gg.modl.minecraft.core.punishment.PunishmentKindText;
import gg.modl.minecraft.core.text.ChatText;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static gg.modl.minecraft.core.util.Java8Collections.listOf;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class PunishmentItemRenderer {
    private static final String STATUS_KEY_PREFIX = "menus.history_item";
    private static final Pattern WORDS = Pattern.compile("[^\\p{L}\\p{N}]+");

    private PunishmentItemRenderer() {}

    public static CirrusItem renderSubject(Punishment punishment) {
        return render(punishment, PunishmentKindText.typeName(PluginServices.locale(), punishment), "menus.history_item",
                Collections.emptyMap(), false);
    }

    public static CirrusItem render(Punishment punishment, ChatText typeName, String loreKeyPrefix, Map<String, ?> extraVars) {
        return render(punishment, typeName, loreKeyPrefix, extraVars, true);
    }

    private static CirrusItem render(Punishment punishment, ChatText typeName, String loreKeyPrefix,
                                     Map<String, ?> extraVars, boolean clickable) {
        LocaleManager locale = PluginServices.locale();
        boolean isKick = punishment.isKickType();
        boolean isActive = !isKick && isEffectivelyActive(punishment);

        ChatText statusLine = buildStatusLine(locale, punishment, isKick, isActive);

        List<ChatText> noteLines = new ArrayList<>();
        for (Note note : punishment.getStaffNotes()) noteLines.add(formatNote(locale, note));
        ChatText notesText = ChatText.joinLines(noteLines);

        Map<String, Object> vars = new HashMap<>();
        vars.put("punishment_id", punishment.getId());
        vars.put("punishment_type", typeName);
        vars.put("details", titleDetails(locale, punishment, typeName, isKick));
        vars.put("status_line", statusLine);
        vars.put("channels", channelsLine(locale, punishment));
        vars.put("notes", notesText);
        vars.put("modifications", ChatText.joinLines(ModificationLines.of(locale, punishment.getModifications())));
        vars.put("reason", locale.renderedReason(punishment.getIssuedReason()));
        vars.put("issuer", punishment.getIssuerName());
        vars.put("issued_date", MenuItems.formatDate(punishment.getIssued()));
        Object issuedServerObj = punishment.getDataMap().get("issuedServer");
        String issuedServer = issuedServerObj instanceof String ? ((String) issuedServerObj).trim() : "";
        vars.put("issued_server", issuedServer);
        if (extraVars != null) vars.putAll(extraVars);

        List<ChatText> lore = renderLore(locale.textLines(loreKeyPrefix + ".lore"), vars);

        if (clickable) lore = MenuItems.loreSections(lore, listOf(locale.text(loreKeyPrefix + ".click_hint")));

        String titleKey = isActive ? loreKeyPrefix + ".title_active" : loreKeyPrefix + ".title_inactive";
        ChatText title = locale.text(titleKey, vars);
        CirrusItemType itemType = itemType(punishment);

        return CirrusItem.of(
                itemType,
                CirrusText.element(title),
                MenuItems.lore(lore)
        );
    }

    static ChatText formatNote(LocaleManager locale, Note note) {
        return locale.text(STATUS_KEY_PREFIX + ".note_format", mapOf(
                "note_date", MenuItems.formatDate(note.getDate()),
                "note_issuer", locale.orUnknown(note.getIssuerName()),
                "note", ChatText.value(note.getText())));
    }

    static ChatText channelsLine(LocaleManager locale, Punishment punishment) {
        boolean chat = punishment.mutes(MuteSlot.CHAT);
        boolean voice = punishment.mutes(MuteSlot.VOICE);
        if (!chat && !voice) return ChatText.empty();
        return locale.text(STATUS_KEY_PREFIX + ".channels", mapOf("channels", locale.muteChannels(chat, voice)));
    }

    static List<ChatText> renderLore(List<ChatText> template, Map<String, ?> vars) {
        List<ChatText> kept = new ArrayList<>();
        for (ChatText line : template) {
            if (!everyPlaceholderEmpty(line, vars)) kept.add(line);
        }
        return MenuItems.compactSpacers(MenuItems.renderLore(kept, vars));
    }

    private static boolean everyPlaceholderEmpty(ChatText line, Map<String, ?> vars) {
        String text = line.plainText();
        boolean anyPlaceholder = false;
        for (Map.Entry<String, ?> entry : vars.entrySet()) {
            if (!text.contains("{" + entry.getKey() + "}")) continue;
            if (!MenuItems.isBlank(entry.getValue())) return false;
            anyPlaceholder = true;
        }
        return anyPlaceholder;
    }

    private static ChatText titleDetails(LocaleManager locale, Punishment punishment, ChatText typeName, boolean isKick) {
        ChatText details = isKick ? ChatText.empty() : initialDuration(locale, punishment);
        ChatText kind = PunishmentKindText.kindOf(locale, punishment);
        if (!kind.isEmpty() && !namesKind(typeName.plainText(), kind.plainText().trim())) {
            details = details.isEmpty() ? kind : details.append(ChatText.literal(" ")).append(kind);
        }
        if (details.isEmpty()) return ChatText.empty();
        return locale.text("menus.punishment_kind.details", mapOf("details", details));
    }

    static boolean namesKind(String typeName, String kind) {
        for (String word : WORDS.split(typeName)) {
            if (word.equalsIgnoreCase(kind)) return true;
        }
        return false;
    }

    private static ChatText initialDuration(LocaleManager locale, Punishment punishment) {
        Long duration = punishment.getDuration();
        if (duration == null || duration <= 0) return locale.text("general.permanent");
        return MenuItems.formatDuration(duration);
    }

    static ChatText buildStatusLine(LocaleManager locale, Punishment punishment, boolean isKick,
                                          boolean isActive) {
        Instant pardonDate = isKick ? null : punishment.getPardonDate();
        if (isKick) {
            return ChatText.empty();
        }
        if (pardonDate != null) {
            return locale.text(STATUS_KEY_PREFIX + ".status_pardoned",
                    mapOf("pardoned", MenuItems.formatTimeSince(pardonDate)));
        }
        Instant rollbackDate = punishment.getRollbackDate();
        if (rollbackDate != null) {
            return locale.text(STATUS_KEY_PREFIX + ".status_rolled_back",
                    mapOf("rolled_back", MenuItems.formatTimeSince(rollbackDate)));
        }
        if (punishment.getStarted() == null) {
            return locale.text(STATUS_KEY_PREFIX + ".status_unstarted");
        }
        Instant expiry = punishment.getEffectiveExpiry();
        if (isActive) {
            if (expiry == null) return locale.text(STATUS_KEY_PREFIX + ".status_permanent");
            long remaining = Math.max(0, expiry.toEpochMilli() - System.currentTimeMillis());
            return locale.text(STATUS_KEY_PREFIX + ".status_active", mapOf("expiry", MenuItems.formatDuration(remaining)));
        }
        Object expired = expiry != null ? MenuItems.formatTimeSince(expiry) : locale.text("general.not_available");
        return locale.text(STATUS_KEY_PREFIX + ".status_inactive", mapOf("expired", expired));
    }

    public static boolean isEffectivelyActive(Punishment punishment) {
        return punishment.getStarted() != null && punishment.isActive();
    }

    public static CirrusItemType itemType(Punishment punishment) {
        int ordinal = punishment.getTypeOrdinal();

        Cache cache = PluginServices.cache();
        if (cache != null) {
            Map<Integer, String> items = cache.getPunishmentTypeItems();
            if (items != null) {
                String itemId = items.get(ordinal);
                if (itemId != null) return CirrusItemType.of(itemId);
            }
        }

        if (punishment.isBanType()) return CirrusItemType.BARRIER;
        if (punishment.isMuteType()) return CirrusItemType.PAPER;
        if (punishment.isKickType()) return CirrusItemType.LEATHER_BOOTS;
        return CirrusItemType.PAPER;
    }
}
