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

    private HistoryCommand historyCommand(Punishment punishment) {
        return new HistoryCommand(TestHttpClients.connected(clientWith(Collections.<Note>emptyList(),
                Collections.singletonList(punishment))), platform, cache, locale, new PunishmentTypeCacheManager());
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
