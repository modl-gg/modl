package gg.modl.backend.settings.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import gg.modl.backend.settings.data.SettingsType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;

class SettingsCodecTest {

    private static final StoredSettings DEFAULTS = new StoredSettings();
    private static final SettingsCodec<Layout> LAYOUT = SettingsCodec.withDefaults(Layout.class, () -> Layout.DEFAULT);
    private final SettingsCodec<StoredSettings> codec = SettingsCodec.withoutDefaults(StoredSettings.class, () -> DEFAULTS);

    @Test
    void keepsStoredValuesWhenTheDocumentHasKeysTheTypeNoLongerDeclares() {
        StoredSettings decoded = codec.decode(Map.of("name", "Network", "limit", 7, "removedOption", true));

        assertEquals("Network", decoded.getName());
        assertEquals(7, decoded.getLimit());
    }

    @Test
    void readsNullPrimitivesAsTheirDefault() {
        Map<String, Object> document = new HashMap<>();
        document.put("name", "Network");
        document.put("limit", null);

        assertEquals(0, codec.decode(document).getLimit());
    }

    @Test
    void fallsBackToDefaultsWhenAStoredValueHasTheWrongShape() {
        assertSame(DEFAULTS, codec.decode(Map.of("limit", Map.of("nested", "object"))));
    }

    @Test
    void aStrictDecodeRefusesAValueOfTheWrongShape() {
        assertThrows(JacksonException.class, () -> codec.decodeStrict(Map.of("limit", Map.of("nested", "object"))));
    }

    @Test
    void aDecodeForAWriteRefusesAValueOfTheWrongShapeWithAMachineCode() {
        UnreadableSettingsException refused = assertThrows(UnreadableSettingsException.class,
            () -> codec.decodeForWrite(Map.of("limit", Map.of("nested", "object"))));

        assertEquals(UnreadableSettingsException.CODE, refused.getMachineCode());
        assertEquals("The stored Stored settings cannot be read by this version of modl", refused.getMessage());
    }

    @Test
    void aListCodecIsNamedAfterItsDocument() {
        SettingsCodec<List<StoredSettings>> list =
            SettingsCodec.of(SettingsType.PUNISHMENT_TYPES, new TypeReference<List<StoredSettings>>() {}, List::of);

        UnreadableSettingsException refused = assertThrows(UnreadableSettingsException.class,
            () -> list.decodeForWrite(List.of(Map.of("limit", "many"))));

        assertEquals("The stored punishmentTypes settings cannot be read by this version of modl", refused.getMessage());
    }

    @Test
    void aDecodeForAWriteStartsFromTheDefaultsForMissingOrEmptyDocuments() {
        assertSame(DEFAULTS, codec.decodeForWrite(null));
        assertSame(DEFAULTS, codec.decodeForWrite(Map.of()));
        assertEquals(7, codec.decodeForWrite(Map.of("limit", 7)).getLimit());
    }

    @Test
    void fallsBackToDefaultsForMissingOrEmptyDocuments() {
        assertSame(DEFAULTS, codec.decode(null));
        assertSame(DEFAULTS, codec.decode(Map.of()));
    }

    @Test
    void aPlainCodecReadsAMissingPrimitiveAsItsJavaDefault() {
        assertFalse(SettingsCodec.withoutDefaults(Layout.class, () -> Layout.DEFAULT).decode(Map.of("title", "")).enabled());
    }

    @Test
    void aCodecWithDefaultsReadsAMissingTopLevelFieldAsItsDefault() {
        Layout decoded = LAYOUT.decode(Map.of("title", "Network"));

        assertEquals(new Layout(true, "Network", Layout.DEFAULT.limits(), Layout.DEFAULT.tags()), decoded);
    }

    @Test
    void aCodecWithDefaultsReadsAMissingNestedFieldAsItsDefault() {
        Layout decoded = LAYOUT.decode(Map.of("enabled", false, "limits", Map.of("daily", 3)));

        assertEquals(new Layout(false, "Default", new Limits(3, 60), Layout.DEFAULT.tags()), decoded);
    }

    @Test
    void aCodecWithDefaultsKeepsStoredListsAndExplicitNullsAsStored() {
        Map<String, Object> document = new HashMap<>();
        document.put("title", null);
        document.put("tags", List.of());

        assertEquals(new Layout(true, "", Layout.DEFAULT.limits(), List.of()), LAYOUT.decode(document));
    }

    @Test
    void aCodecWithDefaultsFillsMissingFieldsForAWriteToo() {
        assertEquals(Layout.DEFAULT.limits(), LAYOUT.decodeForWrite(Map.of("title", "Network")).limits());
        assertEquals(new Layout(true, "Network", Layout.DEFAULT.limits(), Layout.DEFAULT.tags()),
            LAYOUT.decodeJson("{\"title\":\"Network\"}"));
    }

    @Test
    void aCodecWithDefaultsStillFallsBackToTheDefaultsForAValueOfTheWrongShape() {
        assertSame(Layout.DEFAULT, LAYOUT.decode(Map.of("limits", "daily")));
    }

    @Test
    void aCodecWithDefaultsReplacesAStoredMapWholesale() {
        SettingsCodec<Quotas> quotas = SettingsCodec.withDefaults(Quotas.class, () -> Quotas.DEFAULT);

        Quotas decoded = quotas.decode(Map.of("perChannel", Map.of("voice", 3)));

        assertEquals(Map.of("voice", 3), decoded.perChannel());
        assertEquals(Quotas.DEFAULT.limits(), decoded.limits());
    }

    @Test
    void aCodecWithDefaultsMergesANestedBeanField() {
        SettingsCodec<Quotas> quotas = SettingsCodec.withDefaults(Quotas.class, () -> Quotas.DEFAULT);

        Quotas decoded = quotas.decode(Map.of("window", Map.of("minutes", 5)));

        assertEquals(5, decoded.window().getMinutes());
        assertEquals(Quotas.DEFAULT.window().getCount(), decoded.window().getCount());
    }

    @Test
    void encodesValuesAsPlainDocuments() {
        StoredSettings settings = new StoredSettings();
        settings.setName("Network");
        settings.setLimit(3);

        assertEquals(Map.of("name", "Network", "limit", 3), codec.encode(settings));
    }

    static final class StoredSettings {
        private String name;
        private int limit;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public int getLimit() {
            return limit;
        }

        public void setLimit(int limit) {
            this.limit = limit;
        }
    }

    record Layout(boolean enabled, String title, Limits limits, List<String> tags) {
        static final Layout DEFAULT = new Layout(true, "Default", new Limits(10, 60), List.of("rules"));

        Layout {
            title = title == null ? "" : title;
        }
    }

    record Limits(int daily, int hourly) {
    }

    record Quotas(Map<String, Integer> perChannel, Limits limits, Window window) {
        static final Quotas DEFAULT = new Quotas(Map.of("chat", 10, "voice", 5), new Limits(10, 60), new Window(15, 4));
    }

    static final class Window {
        private int minutes;
        private int count;

        Window() {
        }

        Window(int minutes, int count) {
            this.minutes = minutes;
            this.count = count;
        }

        public int getMinutes() {
            return minutes;
        }

        public void setMinutes(int minutes) {
            this.minutes = minutes;
        }

        public int getCount() {
            return count;
        }

        public void setCount(int count) {
            this.count = count;
        }
    }
}
