package gg.modl.voice.settings;

import com.buf.validate.FieldRules;
import com.buf.validate.UInt32Rules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.FieldDescriptor;
import gg.modl.proto.modl.v1.VoiceSettings;
import gg.modl.voice.format.VoiceLimits;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceSettingBoundsTest {
    private static final int TARGET_AND_REPORTER = 2;

    @Test
    void everyBoundedNumberInTheWireMessageHasOneSettingWithTheSameRange() {
        Set<String> ruledFields = VoiceSettings.getDescriptor().getFields().stream()
                .filter(field -> rulesOf(field).hasUint32())
                .map(FieldDescriptor::getName)
                .collect(Collectors.toSet());
        Set<String> settings = Arrays.stream(VoiceNumberSetting.values())
                .map(VoiceSettingBoundsTest::fieldName)
                .collect(Collectors.toSet());

        assertEquals(ruledFields, settings);
        for (VoiceNumberSetting setting : VoiceNumberSetting.values()) {
            UInt32Rules rules = rulesOf(VoiceSettings.getDescriptor().findFieldByName(fieldName(setting))).getUint32();
            assertEquals(rules.getGte(), setting.min(), setting.name());
            assertEquals(rules.getLte(), setting.max(), setting.name());
            assertTrue(setting.accepts(setting.defaultValue()), setting.name());
        }
    }

    @Test
    void theMostContextSpeakersLeaveATrackForTheTargetAndTheReporter() {
        VoiceNumberSetting speakers = VoiceNumberSetting.MAX_CONTEXT_SPEAKERS;

        assertEquals(VoiceLimits.MAX_TRACKS, speakers.max() + TARGET_AND_REPORTER);
        assertFalse(speakers.accepts(speakers.max() + 1));
        assertEquals(speakers.max(), speakers.bounded(VoiceLimits.MAX_TRACKS));
    }

    private static String fieldName(VoiceNumberSetting setting) {
        return setting.name().toLowerCase(Locale.ROOT);
    }

    private static FieldRules rulesOf(FieldDescriptor field) {
        return field.getOptions().getExtension(ValidateProto.field);
    }
}
