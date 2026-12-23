package gg.modl.minecraft.core.impl.menus.util;

import dev.simplix.cirrus.item.CirrusItem;
import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.VoiceScope;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.locale.LocaleManager;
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

    private final Cache cache = new Cache(new CachedProfileRegistry());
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
                itemAt(ban, only(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS), MenuSlots.MODIFY_STAT_WIPE).actionHandler());
        assertEquals("toggleAltBlock",
                itemAt(ban, only(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS), MenuSlots.MODIFY_ALT_BLOCK).actionHandler());
    }

    @Test
    void banTogglesAreLockedWithoutTheOptionsRequirement() {
        Punishment ban = Punishment.builder().id("BAN00001").typeOrdinal(2).started(Instant.now()).build();

        assertEquals("noAction", itemAt(ban, only(), MenuSlots.MODIFY_STAT_WIPE).actionHandler());
        assertEquals("noAction", itemAt(ban, only(), MenuSlots.MODIFY_ALT_BLOCK).actionHandler());
    }

    @Test
    void aMuteOffersNeitherBanToggle() {
        List<Integer> slots = new PunishmentModifyItemFactory(oneHour())
                .itemsFor(only(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS)).stream()
                .map(item -> item.slot())
                .collect(Collectors.toList());

        assertFalse(slots.contains(MenuSlots.MODIFY_STAT_WIPE));
        assertFalse(slots.contains(MenuSlots.MODIFY_ALT_BLOCK));
    }

    @Test
    void aMuteWhoseTypeOffersVoiceShowsTheVoiceToggleInItsCurrentState() {
        cache.replacePunishmentTypes(Collections.singletonList(muteType(VoiceScope.CHAT_AND_VOICE)));
        Punishment voiceMuted = Punishment.builder().id("MUTE0001").typeOrdinal(1).started(Instant.now())
                .channels(Arrays.asList(MuteSlot.CHAT, MuteSlot.VOICE)).build();

        CirrusItem toggle = itemAt(voiceMuted, only(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS), MenuSlots.MODIFY_VOICE_MUTE);

        assertEquals("toggleVoiceMute", toggle.actionHandler());
        assertTrue(loreContains(toggle, PluginServices.locale().text("menus.modify_punishment.voice_mute.disable_lore").legacyText()));
        assertEquals("noAction", itemAt(voiceMuted, only(), MenuSlots.MODIFY_VOICE_MUTE).actionHandler());
    }

    @Test
    void aMuteWhoseTypeIsVoiceOnlyOrUnknownHasNoVoiceToggle() {
        for (VoiceScope scope : new VoiceScope[]{VoiceScope.VOICE, VoiceScope.UNKNOWN}) {
            cache.replacePunishmentTypes(Collections.singletonList(muteType(scope)));

            List<String> handlers = new PunishmentModifyItemFactory(oneHour())
                    .itemsFor(only(StaffRequirements.CHANGE_PUNISHMENT_OPTIONS)).stream()
                    .map(CirrusItem::actionHandler)
                    .collect(Collectors.toList());

            assertFalse(handlers.contains("toggleVoiceMute"), scope.name());
        }
    }

    private static PunishmentTypesResponse.PunishmentTypeData muteType(VoiceScope scope) {
        return new PunishmentTypesResponse.PunishmentTypeData("Manual Mute", "ADMINISTRATIVE", "", "", null, null, null,
                null, null, null, null, null, 1, 1, false, scope);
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
