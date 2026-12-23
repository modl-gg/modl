package gg.modl.voice.format;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class VoiceFixturesTest {
    @Test
    void theLimitsFixtureListsEveryLimitWithItsValue() throws IOException, IllegalAccessException {
        List<String> lines = new ArrayList<>();
        for (Field field : VoiceLimits.class.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers)) {
                lines.add(field.getName().toLowerCase(Locale.ROOT).replace('_', '-') + " " + field.get(null));
            }
        }
        lines.sort(Comparator.naturalOrder());
        assertEquals(lines, fixture("voice-limits.txt"));
    }

    @Test
    void theRefusalsFixtureListsEveryRefusalInOrder() throws IOException {
        List<String> texts = new ArrayList<>();
        for (VoiceRefusal refusal : VoiceRefusal.values()) texts.add(refusal.text());
        texts.sort(Comparator.naturalOrder());
        assertEquals(texts, fixture("voice-refusals.txt"));
    }

    static List<String> fixture(String name) throws IOException {
        try (InputStream file = VoiceFixturesTest.class.getResourceAsStream(name)) {
            assertNotNull(file, name);
            return new String(file.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }
}
