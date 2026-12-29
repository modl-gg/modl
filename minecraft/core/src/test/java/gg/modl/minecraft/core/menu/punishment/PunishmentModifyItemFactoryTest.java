package gg.modl.minecraft.core.menu.punishment;

import dev.simplix.cirrus.item.CirrusItem;
import gg.modl.minecraft.api.EnforcementCategory;
import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.response.RecentPunishmentsResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.menu.item.MenuSlots;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.punishment.RecentPunishmentMapper;
import gg.modl.minecraft.core.staff.action.StaffRequirement;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishmentModifyItemFactoryTest {
    private static final long ONE_HOUR = 3_600_000L;
    private static final String CHANGE_DURATION = "changeDuration";

    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private PluginServices services;

    @BeforeEach
    void install() {
        LocaleManager locale = new LocaleManager();
        services = TestPluginServices.install(cache, locale, TestPluginServices.runningGate(cache, locale), null);
    }

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void aPermanentPunishmentOffersNoDurationChangeToStaffWhoCannotShorten() {
        CirrusItem item = durationItem(permanent(), only(StaffRequirements.CHANGE_PUNISHMENT_DURATION));

        assertEquals("noAction", item.actionHandler());
        assertTrue(loreContains(item, PluginServices.locale().text("menus.modify_punishment.duration.needs_pardon").legacyText()));
    }

    @Test
    void aTimedPunishmentIsOfferedForLengtheningAndSaysSo() {
        CirrusItem item = durationItem(oneHour(), only(StaffRequirements.CHANGE_PUNISHMENT_DURATION));

        assertEquals(CHANGE_DURATION, item.actionHandler());
        assertTrue(loreContains(item, PluginServices.locale().text("menus.modify_punishment.duration.lengthen_only").legacyText()));
    }

    @Test
    void durationWithPardonIsOfferedWithoutTheLimit() {
        CirrusItem item = durationItem(permanent(),
                only(StaffRequirements.CHANGE_PUNISHMENT_DURATION, StaffRequirements.PARDON_PUNISHMENT));

        assertEquals(CHANGE_DURATION, item.actionHandler());
    }

    @Test
    void linkedTicketsAreLockedWithoutTicketViewing() {
        CirrusItem item = itemAt(oneHour(), only(StaffRequirements.LINK_PUNISHMENT_TICKETS), MenuSlots.MODIFY_LINKED_TICKETS);

        assertEquals("noAction", item.actionHandler());
    }

    @Test
    void linkedTicketsOpenWithTicketViewing() {
        CirrusItem item = itemAt(oneHour(), only(StaffRequirements.VIEW_TICKETS), MenuSlots.MODIFY_LINKED_TICKETS);

        assertEquals("linkedTickets", item.actionHandler());
    }

    @Test
    void aBanKnownOnlyByItsOrdinalOffersTheStatWipeAndAltBlockToggles() {
        Punishment ban = Punishment.builder().id("BAN00001").typeOrdinal(2).started(Instant.now()).build();

        assertEquals("toggleStatWipe",
                itemAt(ban, only(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS), MenuSlots.MODIFY_FIRST_TYPE_OPTION).actionHandler());
        assertEquals("toggleAltBlock",
                itemAt(ban, only(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS), MenuSlots.MODIFY_SECOND_TYPE_OPTION).actionHandler());
    }

    @Test
    void banTogglesAreLockedWithoutTheOptionsRequirement() {
        Punishment ban = Punishment.builder().id("BAN00001").typeOrdinal(2).started(Instant.now()).build();

        assertEquals("noAction", itemAt(ban, only(), MenuSlots.MODIFY_FIRST_TYPE_OPTION).actionHandler());
        assertEquals("noAction", itemAt(ban, only(), MenuSlots.MODIFY_SECOND_TYPE_OPTION).actionHandler());
    }

    @Test
    void aMuteOffersNeitherBanToggle() {
        List<Integer> slots = new PunishmentModifyItemFactory(oneHour())
                .itemsFor(only(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS)).stream()
                .map(item -> item.slot())
                .collect(Collectors.toList());

        assertFalse(slots.contains(MenuSlots.MODIFY_FIRST_TYPE_OPTION));
        assertFalse(slots.contains(MenuSlots.MODIFY_SECOND_TYPE_OPTION));
    }

    @Test
    void aMuteShowsTheVoiceToggleInTheStaffChoiceEvenWhenVoiceIsNotEnforced() {
        Punishment chatOnlyForNow = Punishment.builder().id("MUTE0001").typeOrdinal(1).started(Instant.now())
                .channels(Collections.singletonList(MuteSlot.CHAT)).voiceChoice(true).build();

        CirrusItem toggle = itemAt(chatOnlyForNow, only(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS),
                MenuSlots.MODIFY_FIRST_TYPE_OPTION);

        assertEquals("toggleVoiceMute", toggle.actionHandler());
        assertTrue(loreContains(toggle, PluginServices.locale().text("menus.modify_punishment.voice_mute.disable_lore").legacyText()));
        assertEquals("noAction", itemAt(chatOnlyForNow, only(), MenuSlots.MODIFY_FIRST_TYPE_OPTION).actionHandler());
    }

    @Test
    void aMuteWithoutAVoiceChoiceHasNoVoiceToggle() {
        List<String> handlers = new PunishmentModifyItemFactory(oneHour())
                .itemsFor(only(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS)).stream()
                .map(CirrusItem::actionHandler)
                .collect(Collectors.toList());

        assertFalse(handlers.contains("toggleVoiceMute"));
    }

    @Test
    void theDurationOfAnEndedPunishmentIsLocked() {
        Predicate<StaffRequirement> everything = requirement -> true;
        String ended = PluginServices.locale().text("menus.modify_punishment.duration.ended").legacyText();
        Instant longAgo = Instant.now().minusMillis(3 * ONE_HOUR);
        Punishment expired = Punishment.builder().id("MUTE0001").typeOrdinal(1).started(longAgo)
                .dataMap(Collections.singletonMap("duration", (Object) ONE_HOUR)).build();
        Punishment pardoned = Punishment.builder().id("MUTE0001").typeOrdinal(1).started(longAgo)
                .modifications(Collections.singletonList(
                        new Modification(Modification.Type.MANUAL_PARDON, "Staff", Instant.now(), null))).build();
        Punishment kick = Punishment.builder().id("KICK0001").typeOrdinal(0).started(longAgo).build();

        for (Punishment over : Arrays.asList(expired, pardoned, kick)) {
            CirrusItem item = durationItem(over, everything);
            assertEquals("noAction", item.actionHandler(), over.getId());
            assertTrue(loreContains(item, ended), over.getId());
        }
    }

    @Test
    void theDurationOfAPunishmentThatHasNotStartedCanStillChange() {
        Punishment waiting = Punishment.builder().id("BAN00001").typeOrdinal(2).build();

        assertEquals(CHANGE_DURATION, durationItem(waiting, requirement -> true).actionHandler());
    }

    @Test
    void aStoredBanKeepsItsMenuAfterItsTypeBecameAMute() {
        Punishment stored = RecentPunishmentMapper.toPunishment(RecentPunishmentsResponse.RecentPunishment.builder()
                .id("BAN00001").typeOrdinal(1).started(Instant.now()).category(EnforcementCategory.BAN).build());

        assertEquals("toggleStatWipe",
                itemAt(stored, only(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS), MenuSlots.MODIFY_FIRST_TYPE_OPTION).actionHandler());
    }

    @Test
    void aRecentMuteKeepsItsChannelsAndItsVoiceChoice() {
        Punishment recent = RecentPunishmentMapper.toPunishment(RecentPunishmentsResponse.RecentPunishment.builder()
                .id("MUTE0001").typeOrdinal(1).started(Instant.now()).category(EnforcementCategory.MUTE)
                .channels(Arrays.asList(MuteSlot.CHAT, MuteSlot.VOICE)).voiceChoice(true).build());

        assertEquals(Arrays.asList(MuteSlot.CHAT, MuteSlot.VOICE), recent.getChannels());
        assertEquals("toggleVoiceMute",
                itemAt(recent, only(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS), MenuSlots.MODIFY_FIRST_TYPE_OPTION).actionHandler());
    }

    private static CirrusItem durationItem(Punishment punishment, Predicate<StaffRequirement> allows) {
        return itemAt(punishment, allows, MenuSlots.MODIFY_DURATION);
    }

    private static CirrusItem itemAt(Punishment punishment, Predicate<StaffRequirement> allows, int slot) {
        return new PunishmentModifyItemFactory(punishment).itemsFor(allows).stream()
                .filter(item -> item.slot() == slot)
                .findFirst()
                .orElseThrow(IllegalStateException::new);
    }

    private static boolean loreContains(CirrusItem item, String line) {
        StringBuilder joined = new StringBuilder();
        item.lore().forEach(element -> joined.append(' ').append(element.asLegacyText()));
        return plain(joined.toString()).contains(plain(line));
    }

    private static String plain(String text) {
        return text.replaceAll("[\u00a7&].", "").replaceAll("\\s+", " ").trim();
    }

    private static Predicate<StaffRequirement> only(StaffRequirement... granted) {
        List<StaffRequirement> allowed = Arrays.asList(granted);
        return allowed::contains;
    }

    private static Punishment permanent() {
        return Punishment.builder().id("MUTE0001").typeOrdinal(1).started(Instant.now()).build();
    }

    private static Punishment oneHour() {
        return Punishment.builder().id("MUTE0001").typeOrdinal(1).started(Instant.now())
                .dataMap(Collections.singletonMap("duration", (Object) ONE_HOUR)).build();
    }
}
