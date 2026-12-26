package gg.modl.minecraft.core.imports;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.modl.minecraft.core.imports.source.PunishmentKind;
import gg.modl.minecraft.core.imports.source.PunishmentScope;
import gg.modl.minecraft.core.imports.source.Removal;
import gg.modl.minecraft.core.imports.source.SourcePlayer;
import gg.modl.minecraft.core.imports.source.SourcePunishment;
import gg.modl.proto.fixtures.PluginImportFile;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportExportWriterTest {
    private static final String WARNING_TEXT = "No reason specified";
    private static final long ISSUED = 1_700_000_000_000L;

    @TempDir
    Path folder;

    @Test
    void aBanWithoutAReasonCarriesNeitherAReasonNorACopyInItsNotes() throws IOException {
        JsonObject ban = exportOf(punishment("ban", PunishmentKind.BAN, null)).getAsJsonArray("punishments").get(0).getAsJsonObject();

        assertFalse(ban.has("reason"));
        assertEquals(0, ban.getAsJsonArray("notes").size());
    }

    @Test
    void aBanKeepsItsReasonWithoutACopyInItsNotes() throws IOException {
        JsonObject ban = exportOf(punishment("ban", PunishmentKind.BAN, "griefing")).getAsJsonArray("punishments").get(0).getAsJsonObject();

        assertEquals("griefing", ban.get("reason").getAsString());
        assertEquals(0, ban.getAsJsonArray("notes").size());
    }

    @Test
    void theFileIsTheOneTheBackendReads() throws IOException {
        SourcePlayer first = new SourcePlayer("dfc1d5fe-106e-47b2-93b0-f2a9b0dc1f86",
                List.of(new SourcePlayer.Username("FormerName", at("2024-02-01T09:00:00Z"), at("2024-05-20T18:30:00Z")),
                        new SourcePlayer.Username("CurrentName", at("2025-06-10T12:00:00Z"), at("2025-06-10T12:00:00Z"))),
                List.of(new SourcePlayer.Address("203.0.113.7", at("2024-02-01T09:00:00Z"), at("2024-05-20T18:30:00Z"), 2),
                        new SourcePlayer.Address("198.51.100.20", at("2025-06-10T12:00:00Z"), at("2025-06-10T12:00:00Z"), 1)),
                List.of(
                        SourcePunishment.builder().id("litebans-ban-1").kind(PunishmentKind.BAN).reason("Cheating")
                                .issuedAt(at("2025-07-01T20:15:00Z")).issuerName("Console").inForce(true)
                                .scope(PunishmentScope.IP_WIDE).build(),
                        SourcePunishment.builder().id("litebans-mute-2").kind(PunishmentKind.MUTE).reason("Insults")
                                .issuedAt(at("2024-04-01T14:00:00Z")).issuerName("Moderator").duration(604_800_000)
                                .removal(new Removal("Admin", at("2024-04-03T08:00:00Z"), "Appeal accepted")).build(),
                        SourcePunishment.builder().id("litebans-kick-3").kind(PunishmentKind.KICK)
                                .issuedAt(at("2024-05-20T18:45:00Z")).build(),
                        SourcePunishment.builder().id("litebans-warning-4").kind(PunishmentKind.WARNING).reason("Stop spamming")
                                .issuedAt(at("2024-03-01T10:00:00Z")).issuerName("Moderator").build(),
                        SourcePunishment.builder().id("litebans-note-5").kind(PunishmentKind.NOTE)
                                .reason("Asked about the shop rules").issuedAt(at("2024-03-02T10:00:00Z")).issuerName("Moderator").build()));
        SourcePlayer second = new SourcePlayer("0f8fad5b-d9cb-469f-a165-70867728950e",
                List.of(new SourcePlayer.Username("SecondPlayer", at("2025-01-05T16:20:00Z"), at("2025-01-05T16:20:00Z"))),
                List.of(), List.of());
        Path target = folder.resolve("export.json");

        try (ImportExportWriter writer = new ImportExportWriter("litebans", target, Long.MAX_VALUE, 2,
                Instant.parse("2026-01-15T10:00:00Z"), WARNING_TEXT)) {
            writer.write(first, first.getPunishments(), true);
            writer.write(second, second.getPunishments(), true);
            writer.finish();
        }

        assertEquals(JsonParser.parseString(PluginImportFile.json()), JsonParser.parseString(Files.readString(target)));
    }

    private static long at(String instant) {
        return Instant.parse(instant).toEpochMilli();
    }

    @Test
    void aWarningWithoutTextGetsTheWarningTextAndAnEmptyNoteIsDropped() throws IOException {
        JsonArray notes = exportOf(
                punishment("warning", PunishmentKind.WARNING, null),
                punishment("note", PunishmentKind.NOTE, null)).getAsJsonArray("notes");

        assertEquals(1, notes.size());
        assertEquals("WARNING", notes.get(0).getAsJsonObject().get("kind").getAsString());
        assertEquals(WARNING_TEXT, notes.get(0).getAsJsonObject().get("text").getAsString());
    }

    @Test
    void anExportOverTheLimitStillClosesItsFile() throws IOException {
        ClosingRecorder target = new ClosingRecorder();
        List<SourcePunishment> list = Collections.singletonList(punishment("ban", PunishmentKind.BAN, "griefing"));
        SourcePlayer player = new SourcePlayer("dfc1d5fe-106e-47b2-93b0-f2a9b0dc1f86", Collections.emptyList(), Collections.emptyList(), list);
        ImportExportWriter writer = new ImportExportWriter("test", target, 16, 1, Instant.ofEpochMilli(ISSUED), WARNING_TEXT);
        writer.write(player, list, false);

        assertThrows(IOException.class, writer::finish);
        assertTrue(writer.limitExceeded());
        closeAfterTheLimit(writer);

        assertTrue(target.closed);
    }

    private static void closeAfterTheLimit(ImportExportWriter writer) {
        try {
            writer.close();
        } catch (IOException limitReached) {
            assertTrue(writer.limitExceeded());
        }
    }

    private JsonObject exportOf(SourcePunishment... punishments) throws IOException {
        Path target = folder.resolve("export.json");
        List<SourcePunishment> list = Arrays.asList(punishments);
        SourcePlayer player = new SourcePlayer("dfc1d5fe-106e-47b2-93b0-f2a9b0dc1f86", Collections.emptyList(), Collections.emptyList(), list);
        try (ImportExportWriter writer = new ImportExportWriter("test", target, Long.MAX_VALUE, 1, Instant.ofEpochMilli(ISSUED), WARNING_TEXT)) {
            writer.write(player, list, false);
            writer.finish();
        }
        JsonObject root = JsonParser.parseString(new String(Files.readAllBytes(target), StandardCharsets.UTF_8)).getAsJsonObject();
        return root.getAsJsonArray("players").get(0).getAsJsonObject();
    }

    private static SourcePunishment punishment(String id, PunishmentKind kind, @Nullable String reason) {
        return SourcePunishment.builder().id(id).kind(kind).reason(reason).issuedAt(ISSUED).build();
    }

    private static final class ClosingRecorder extends ByteArrayOutputStream {
        private boolean closed;

        @Override
        public void close() {
            closed = true;
        }
    }
}
