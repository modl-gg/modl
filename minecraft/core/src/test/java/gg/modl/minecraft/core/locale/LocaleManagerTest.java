package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.support.TempConfigs;
import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocaleManagerTest {
    private static final String KEY = "general.unknown";

    @TempDir
    Path folder;

    @Test
    void anOverrideFileCreatedAfterStartIsReadOnReload() throws IOException {
        Path override = folder.resolve("en_US.yml");
        LocaleManager locale = new LocaleManager("en_US", override);
        String bundled = locale.text(KEY).legacyText();

        TempConfigs.write(override, "general:", "  unknown: \"&dNobody knows\"");
        locale.reloadLocale();
        assertEquals("§dNobody knows", locale.text(KEY).legacyText());

        Files.delete(override);
        locale.reloadLocale();
        assertEquals(bundled, locale.text(KEY).legacyText());
    }

    @Test
    void aCachedTemplateRendersEachCallWithItsOwnValues() throws IOException {
        Path override = folder.resolve("en_US.yml");
        TempConfigs.write(override, "general:", "  unknown: \"&7Hello {name}\"");
        LocaleManager locale = new LocaleManager("en_US", override);

        assertEquals("\u00a77Hello Alex", locale.text(KEY, mapOf("name", "Alex")).legacyText());
        assertEquals("\u00a77Hello Sam", locale.text(KEY, mapOf("name", "Sam")).legacyText());
        assertEquals("\u00a77Hello {name}", locale.text(KEY).legacyText());
    }

    @Test
    void numericAndEmptyListItemsOfAnOverrideRenderAsText() throws IOException {
        Path override = folder.resolve("en_US.yml");
        TempConfigs.write(override, "standing_gui:", "  social_status:", "    description:", "      Low:",
                "        - 5", "        - ", "        - \"&7Fine\"");
        LocaleManager locale = new LocaleManager("en_US", override);

        List<String> lines = locale.textLines("standing_gui.social_status.description.Low").stream()
                .map(ChatText::legacyText).collect(Collectors.toList());

        assertEquals(Arrays.asList("5", "", "\u00a77Fine"), lines);
    }

    @Test
    void onlyBundledLocalesAreReportedAsBundled() {
        assertTrue(LocaleManager.isBundled("en_US"));
        assertFalse(LocaleManager.isBundled("xx_XX"));
    }

    @Test
    void aMessageListIsOnlyFoundWhereOneExists() {
        LocaleManager locale = new LocaleManager();

        assertTrue(locale.hasMessageList("standing_gui.social_status.description.Low"));
        assertFalse(locale.hasMessageList("standing_gui.social_status.description.Unknown"));
        assertFalse(locale.hasMessageList(KEY));
    }
}
