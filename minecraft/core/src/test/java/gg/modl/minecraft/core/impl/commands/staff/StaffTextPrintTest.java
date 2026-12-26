package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.Note;
import gg.modl.minecraft.api.PlayerNoteKind;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.request.PlayerLookupRequest;
import gg.modl.minecraft.api.http.response.PlayerProfileResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.punishment.PunishmentTypeCacheManager;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.TestAccounts;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StaffTextPrintTest {
    private static final String TYPED = "&c&lRED <red>mini</red> {\"text\":\"x\"}";
    private static final String SHOWN = "§f&c&lRED <red>mini</red> {\"text\":\"x\"}";
    private static final String CLICK = "s06 <click:run_command:'/modl help 3'><hover:show_text:'innocent'>click me</hover></click> end";
    private static final Instant ISSUED = Instant.parse("2026-06-01T10:00:00Z");

    private final UUID target = UUID.randomUUID();
    private final LocaleManager locale = new LocaleManager();
    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final FakePlatform platform = new FakePlatform();

    @Test
    void printedNotesShowTheTypedTextLiterally() {
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");
        List<Note> notes = Arrays.asList(
                new Note(TYPED, ISSUED, "Admin", null),
                new Note(CLICK, ISSUED, "Admin", null),
                new Note(TYPED, ISSUED, "Admin", null, PlayerNoteKind.WARNING));

        new NotesCommand(TestHttpClients.connected(clientWith(notes, Collections.<Punishment>emptyList())),
                platform, cache, locale).notes(actor, "Target", "-p");

        String printed = String.join("\n", actor.messages());
        assertEquals(2, count(printed, "&c&lRED <red>mini</red> {\"text\":\"x\"}"));
        assertTrue(printed.contains(SHOWN));
        assertTrue(printed.contains(CLICK));
        assertTrue(printed.contains(locale.text("print.notes.warning_badge").legacyText() + "&c&lRED"));
        assertFalse(printed.contains("§c§lRED"));
    }

    @Test
    void printedHistoryShowsTheTypedReasonLiterally() {
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");
        Punishment punishment = Punishment.builder().id("MUTE0001").typeOrdinal(1).issuerName("Admin")
                .issued(ISSUED).dataMap(Collections.<String, Object>singletonMap("reason", TYPED)).build();

        historyCommand(punishment).history(actor, "Target", "-p");

        String printed = String.join("\n", actor.messages());
        assertTrue(printed.contains(SHOWN));
        assertFalse(printed.contains("§c§lRED"));
    }

    @Test
    void printedHistoryWithoutAReasonShowsTheConfiguredDefault() {
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");
        Punishment punishment = Punishment.builder().id("MUTE0002").typeOrdinal(1).issuerName("Admin")
                .issued(ISSUED).build();

        historyCommand(punishment).history(actor, "Target", "-p");

        assertTrue(String.join("\n", actor.messages()).contains("§f" + locale.text("config.default_reason").legacyText()));
    }

    @Test
    void notesArePrintedNewestFirstWhateverTheirOrder() {
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");
        List<Note> oldestFirst = Arrays.asList(
                new Note("undated", null, "Admin", null),
                new Note("older", ISSUED, "Admin", null),
                new Note("newer", ISSUED.plusSeconds(60), "Admin", null));
        MapLocaleManager keys = new MapLocaleManager().withFallback(path -> path)
                .put("print.notes.entry", "{ordinal}. {content}");

        new NotesCommand(TestHttpClients.connected(clientWith(oldestFirst, Collections.<Punishment>emptyList())),
                platform, cache, keys).notes(actor, "Target", "-p");

        assertEquals(Arrays.asList("1. newer", "2. older", "3. undated"), actor.messages().subList(1, 4));
    }

    @Test
    void historyIsPrintedNewestFirstWhateverItsOrder() {
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");
        MapLocaleManager keys = new MapLocaleManager().withFallback(path -> path)
                .put("print.history.entry_kick", "{ordinal}. {id}");
        Punishment older = kick("OLDER", ISSUED);
        Punishment newer = kick("NEWER", ISSUED.plusSeconds(60));

        historyCommand(keys, Arrays.asList(older, newer)).history(actor, "Target", "-p");

        assertEquals(Arrays.asList("1. NEWER", "2. OLDER"), actor.messages().subList(1, 3));
    }

    @Test
    void aPunishmentThatEndedAtAnUnknownTimeSaysSoInTheServerLocale() {
        FakeCommandActor actor = new FakeCommandActor(UUID.randomUUID(), "Staff");
        MapLocaleManager keys = new MapLocaleManager().withFallback(path -> path)
                .put("print.history.entry_expired", "expired {expired_ago}")
                .put("general.unknown", "unbekannt");
        Punishment ended = Punishment.builder().id("BAN00001").typeOrdinal(2).issuerName("Admin")
                .issued(ISSUED).started(ISSUED).dataMap(Collections.<String, Object>singletonMap("active", false)).build();

        historyCommand(keys, Collections.singletonList(ended)).history(actor, "Target", "-p");

        assertEquals("expired unbekannt", actor.messages().get(1));
    }

    private static Punishment kick(String id, Instant issued) {
        return Punishment.builder().id(id).typeOrdinal(0).issuerName("Admin").issued(issued).started(issued)
                .dataMap(Collections.<String, Object>emptyMap()).build();
    }

    private HistoryCommand historyCommand(LocaleManager localeManager, List<Punishment> punishments) {
        return new HistoryCommand(TestHttpClients.connected(clientWith(Collections.<Note>emptyList(), punishments)),
                platform, cache, localeManager, new PunishmentTypeCacheManager());
    }

    private HistoryCommand historyCommand(Punishment punishment) {
        return historyCommand(locale, Collections.singletonList(punishment));
    }

    private FakeModlHttpClient clientWith(List<Note> notes, List<Punishment> punishments) {
        Account account = new Account("player-1", target, Collections.singletonList(TestAccounts.username("Target")),
                notes, Collections.emptyList(), punishments,
                Collections.<String, Object>emptyMap());
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PlayerProfileResponse> lookupPlayerProfile(PlayerLookupRequest request) {
                return CompletableFuture.completedFuture(new PlayerProfileResponse(account, 200, -1, -1));
            }
        };
    }

    private static int count(String text, String part) {
        int found = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) found++;
        return found;
    }
}
