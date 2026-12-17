package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.support.LegacyLines;
import gg.modl.minecraft.core.text.ChatText;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PunishmentLoreLinesTest {
    private static final List<ChatText> HISTORY = templates(
            "&7{status_line}", "&f ", "{notes}", "&f ", "&7Server: &f{issued_server}", "&7ID: &f{punishment_id}");
    private static final List<ChatText> RECENT = templates(
            "&7Player: &f{player}", "&7{status_line}", "&f ", "{notes}", "&f ", "&7Server: &f{issued_server}",
            "&7ID: &f{punishment_id}");

    @Test
    void aKickWithoutNotesOrServerShowsOnlyItsId() {
        assertEquals(Arrays.asList("\u00a77ID: \u00a7fK1"), LegacyLines.of(PunishmentItemRenderer.renderLore(HISTORY, vars("", "", ""))));
    }

    @Test
    void aRecentKickKeepsOneSpacerAroundItsNotes() {
        assertEquals(Arrays.asList("\u00a77Player: \u00a7fBob", "\u00a7f ", "\u00a7enote one", "\u00a7enote two", "\u00a7f ", "\u00a77ID: \u00a7fK1"),
                LegacyLines.of(PunishmentItemRenderer.renderLore(RECENT, vars("", ChatText.fromLegacy("&enote one\n&enote two"), ""))));
    }

    @Test
    void aRecentKickWithoutNotesKeepsTheGapBeforeItsId() {
        assertEquals(Arrays.asList("\u00a77Player: \u00a7fBob", "\u00a7f ", "\u00a77ID: \u00a7fK1"),
                LegacyLines.of(PunishmentItemRenderer.renderLore(RECENT, vars("", "", ""))));
    }

    @Test
    void aBanShowsItsStatusServerAndId() {
        assertEquals(Arrays.asList("\u00a77Expires in 5m", "\u00a7f ", "\u00a77Server: \u00a7flobby", "\u00a77ID: \u00a7fK1"),
                LegacyLines.of(PunishmentItemRenderer.renderLore(HISTORY, vars("Expires in 5m", "", "lobby"))));
    }

    private static Map<String, Object> vars(String status, Object notes, String server) {
        Map<String, Object> vars = new HashMap<>();
        vars.put("status_line", status);
        vars.put("notes", notes);
        vars.put("issued_server", server);
        vars.put("punishment_id", "K1");
        vars.put("player", "Bob");
        return vars;
    }

    private static List<ChatText> templates(String... lines) {
        List<ChatText> templates = new ArrayList<>();
        for (String line : lines) templates.add(ChatText.fromLegacy(line));
        return templates;
    }
}
