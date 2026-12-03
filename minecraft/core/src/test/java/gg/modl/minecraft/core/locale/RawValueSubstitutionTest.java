package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;

class RawValueSubstitutionTest {
    private final YamlMessageResolver resolver = new YamlMessageResolver(message -> message);

    @Test
    void aValueNamingAnotherPlaceholderStaysLiteral() {
        assertEquals("{b} {a}", resolver.substituteRawValues("{a} {b}", mapOf("a", "{b}", "b", "{a}")));
    }

    @Test
    void placeholdersWithoutAValueAndSpecialCharactersAreKept() {
        assertEquals("$1\\ {other}", resolver.substituteRawValues("{a} {other}", mapOf("a", "$1\\")));
    }

    @Test
    void appliedPlaceholdersAreNeverSubstitutedAgain() {
        assertEquals("{target} hit Steve", resolver.applyPlaceholders("{player} hit {target}",
                mapOf("player", "{target}", "target", "Steve")));
    }

    @Test
    void playerTextKeepsTheTemplateColorsAndStaysInert() {
        LocaleManager locale = new LocaleManager();

        String shown = locale.getMessageWithPlayerText("intercept.message",
                mapOf(), mapOf("player", "Steve", "message", "&c<br>{player}"));

        assertEquals("§8[Intercept] §fSteve: §7＆c<br>{player}", shown);
    }

    @Test
    void trustedPlaceholdersAreStillColorized() {
        LocaleManager locale = new LocaleManager();

        String shown = locale.getMessageWithPlayerText("intercept.message",
                mapOf("player", "&aSteve"), mapOf("message", "<red>hi"));

        assertEquals("§8[Intercept] §f§aSteve: §7<red>hi", shown);
    }

    @Test
    void onlyTheTemplatesEscapedNewlinesBecomeLineBreaks() {
        assertEquals("a\nb c\\nd", resolver.render("a\\nb {x}", mapOf("x", "c\\nd")));
    }

    @Test
    void rawValuesStayLiteralWhileTheTemplateRendersItsOwnLinesAndColors(@TempDir Path folder) throws IOException {
        Path override = folder.resolve("en_US.yml");
        TempConfigs.write(override, "intercept:", "  message: '&8[Intercept]\\n&7{message}'");
        LocaleManager locale = new LocaleManager("en_US", override);

        String shown = locale.getMessageWithRawValues("intercept.message", mapOf("message", "&c<br>one\\ntwo"));

        assertEquals("§8[Intercept]\n§7&c<br>one\\ntwo", shown);
    }
}
