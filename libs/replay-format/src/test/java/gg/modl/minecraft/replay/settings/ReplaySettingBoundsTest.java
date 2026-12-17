package gg.modl.minecraft.replay.settings;

import com.buf.validate.FieldRules;
import com.buf.validate.StringRules;
import com.buf.validate.UInt32Rules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.FieldDescriptor;
import gg.modl.proto.modl.v1.MinecraftCreateTicketRequest;
import gg.modl.proto.modl.v1.ReplaySettings;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplaySettingBoundsTest {
    private static final String ANTICHEAT_NAME_FIELD = "anticheat_name";
    private static final String AUTOMATED_SOURCE_FIELD = "automated_source";

    @Test
    void everyBoundedNumberInTheWireMessageHasOneSettingWithTheSameRange() {
        Set<String> ruledFields = ReplaySettings.getDescriptor().getFields().stream()
                .filter(field -> rulesOf(field).hasUint32())
                .map(FieldDescriptor::getName)
                .collect(Collectors.toSet());
        Set<String> settings = Arrays.stream(ReplayNumberSetting.values())
                .map(ReplaySettingBoundsTest::fieldName)
                .collect(Collectors.toSet());

        assertEquals(ruledFields, settings);
        for (ReplayNumberSetting setting : ReplayNumberSetting.values()) {
            UInt32Rules rules = rulesOf(ReplaySettings.getDescriptor().findFieldByName(fieldName(setting))).getUint32();
            assertEquals(rules.getGte(), setting.min(), setting.name());
            assertEquals(rules.getLte(), setting.max(), setting.name());
            assertTrue(setting.accepts(setting.defaultValue()), setting.name());
        }
    }

    @Test
    void theAnticheatNameLengthMatchesTheWireMessage() {
        StringRules rules = rulesOf(ReplaySettings.getDescriptor().findFieldByName(ANTICHEAT_NAME_FIELD)).getString();

        assertEquals(1, rules.getMinLen());
        assertEquals(ReplayAnticheatName.MAX_LENGTH, rules.getMaxLen());
        assertTrue(ReplayAnticheatName.accepts(ReplayAnticheatName.DEFAULT));
    }

    @Test
    void anAutomatedReportNamesItsAnticheatWithinTheSameLength() {
        StringRules rules = rulesOf(MinecraftCreateTicketRequest.getDescriptor().findFieldByName(AUTOMATED_SOURCE_FIELD)).getString();

        assertEquals(ReplayAnticheatName.MAX_LENGTH, rules.getMaxLen());
    }

    @Test
    void numbersAreBoundedAndMissingOrNegativeOnesReadAsTheDefault() {
        ReplayNumberSetting window = ReplayNumberSetting.WINDOW_SECONDS;

        assertEquals(window.defaultValue(), window.bounded(0));
        assertEquals(window.defaultValue(), window.bounded(-30));
        assertEquals(window.min(), window.bounded(window.min() - 1));
        assertEquals(window.max(), window.bounded(window.max() + 1));
        assertEquals(window.min() + 1, window.bounded(window.min() + 1));
        assertFalse(window.accepts(window.max() + 1));
    }

    @Test
    void blankOrLongAnticheatNamesReadAsTheDefault() {
        List<String> refused = Arrays.asList(null, "", "   ", "x".repeat(ReplayAnticheatName.MAX_LENGTH + 1));

        for (String name : refused) {
            assertFalse(ReplayAnticheatName.accepts(name), String.valueOf(name));
            assertEquals(ReplayAnticheatName.DEFAULT, ReplayAnticheatName.orDefault(name));
        }
        assertEquals("Grim", ReplayAnticheatName.orDefault("  Grim "));
        assertEquals("Grim", ReplayAnticheatName.orDefault("\u2003Grim\t"));
        assertEquals("", ReplayAnticheatName.normalized(null));
        String longest = "x".repeat(ReplayAnticheatName.MAX_LENGTH);
        assertEquals(longest, ReplayAnticheatName.orDefault(longest));
    }

    private static String fieldName(ReplayNumberSetting setting) {
        return setting.name().toLowerCase(Locale.ROOT);
    }

    private static FieldRules rulesOf(FieldDescriptor field) {
        return field.getOptions().getExtension(ValidateProto.field);
    }
}
