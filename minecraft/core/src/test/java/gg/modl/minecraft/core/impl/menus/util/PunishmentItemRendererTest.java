package gg.modl.minecraft.core.impl.menus.util;

import dev.simplix.cirrus.item.CirrusItem;
import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.Note;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishmentItemRendererTest {
    private static final Instant NOTE_DATE = Instant.parse("2025-05-01T10:00:00Z");

    private final LocaleManager locale = new LocaleManager();
    private PluginServices services;

    @BeforeEach
    void install() {
        services = TestPluginServices.install(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), locale);
    }

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void aNoteWithoutAnIssuerRendersWithTheUnknownWord() {
        Note note = new Note("imported note", NOTE_DATE, null, null);
        Punishment punishment = Punishment.builder().id("BAN00001").typeOrdinal(2).issuerName("Console")
                .issued(NOTE_DATE).started(NOTE_DATE).notes(Collections.singletonList(note)).build();

        CirrusItem item = assertDoesNotThrow(() -> PunishmentItemRenderer.renderSubject(punishment));

        StringBuilder lore = new StringBuilder();
        item.lore().forEach(line -> lore.append(line.asLegacyText()).append('\n'));
        assertTrue(lore.toString().contains(locale.unknownWord().legacyText()));
        assertTrue(lore.toString().contains("imported note"));
    }

    @Test
    void noteTextKeepsStaffTypedColorCodesLiteral() {
        Note note = new Note("&cred text", NOTE_DATE, "Moderator", null);

        String formatted = PunishmentItemRenderer.formatNote(locale, note).legacyText();

        assertTrue(formatted.contains("&cred text"));
        assertTrue(formatted.contains("Moderator"));
    }

    @Test
    void typedNoteTextStaysLiteralInTheMenuLore() {
        Note note = new Note("&c&lRED <red>mini</red>", NOTE_DATE, "Moderator", null);
        Punishment punishment = Punishment.builder().id("BAN00003").typeOrdinal(2).issuerName("Console")
                .issued(NOTE_DATE).started(NOTE_DATE).notes(Collections.singletonList(note)).build();

        CirrusItem item = PunishmentItemRenderer.renderSubject(punishment);

        StringBuilder lore = new StringBuilder();
        item.lore().forEach(line -> lore.append(line.asLegacyText()).append('\n'));
        assertTrue(lore.toString().contains("＆c＆lRED <red>mini</red>"));
        assertFalse(lore.toString().contains("§c§lRED"));
    }

    @Test
    void anEndedPunishmentWithoutExpiryShowsTheNotAvailableWord() {
        Punishment punishment = Punishment.builder().id("BAN00002").typeOrdinal(2).issuerName("Console")
                .issued(NOTE_DATE).started(NOTE_DATE)
                .dataMap(Collections.<String, Object>singletonMap("active", false)).build();

        String statusLine = PunishmentItemRenderer.buildStatusLine(locale, punishment, false, false).legacyText();

        assertEquals(locale.text("menus.history_item.status_inactive",
                Collections.singletonMap("expired", locale.text("general.not_available").legacyText())).legacyText(), statusLine);
    }

    @Test
    void aNoteWithoutAnIssuerNamesTheUnknownIssuer() {
        Note note = new Note("text", NOTE_DATE, null, null);

        String formatted = PunishmentItemRenderer.formatNote(locale, note).legacyText();

        assertTrue(formatted.contains(locale.unknownWord().legacyText()));
        assertTrue(formatted.contains(locale.formatDate(NOTE_DATE).legacyText()));
        assertFalse(formatted.contains("{note_issuer}"));
    }

    @Test
    void aMuteNamesTheChannelsItCoversAndABanNamesNone() {
        Punishment mute = Punishment.builder().id("MUTE0001").typeOrdinal(6).issuerName("Console")
                .issued(NOTE_DATE).started(NOTE_DATE).channels(Arrays.asList(MuteSlot.CHAT, MuteSlot.VOICE)).build();
        Punishment voiceOnly = Punishment.builder().id("MUTE0002").typeOrdinal(6).issuerName("Console")
                .issued(NOTE_DATE).started(NOTE_DATE).channels(Collections.singletonList(MuteSlot.VOICE)).build();
        Punishment ban = Punishment.builder().id("BAN00004").typeOrdinal(2).issuerName("Console")
                .issued(NOTE_DATE).started(NOTE_DATE).build();

        assertEquals("Muted in chat and voice chat", PunishmentItemRenderer.channelsLine(locale, mute).plainText());
        assertEquals("Muted in voice chat", PunishmentItemRenderer.channelsLine(locale, voiceOnly).plainText());
        assertTrue(PunishmentItemRenderer.channelsLine(locale, ban).isEmpty());
        StringBuilder lore = new StringBuilder();
        PunishmentItemRenderer.renderSubject(mute).lore().forEach(line -> lore.append(line.asLegacyText()).append('\n'));
        assertTrue(lore.toString().contains("Muted in chat and voice chat"));
    }
}
