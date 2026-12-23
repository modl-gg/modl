package gg.modl.backend.voice.settings;

import static org.assertj.core.api.Assertions.assertThat;

import com.buf.validate.FieldRules;
import com.buf.validate.UInt32Rules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.FieldDescriptor;
import gg.modl.proto.modl.v1.UpdateVoiceChatSettingsRequest;
import gg.modl.voice.settings.VoiceNumberSetting;
import java.util.Arrays;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class VoiceChatSettingsRulesTest {
    @Test
    void everyNumberThePanelCanChangeHasTheRangeOfItsSetting() {
        assertThat(UpdateVoiceChatSettingsRequest.getDescriptor().getFields().stream()
            .filter(field -> rulesOf(field).hasUint32())
            .map(FieldDescriptor::getName))
            .containsExactlyInAnyOrderElementsOf(Arrays.stream(VoiceNumberSetting.values()).map(VoiceChatSettingsRulesTest::fieldName).toList());
        for (VoiceNumberSetting setting : VoiceNumberSetting.values()) {
            UInt32Rules rules = rulesOf(UpdateVoiceChatSettingsRequest.getDescriptor().findFieldByName(fieldName(setting))).getUint32();
            assertThat(rules.getGte()).as(setting.name()).isEqualTo(setting.min());
            assertThat(rules.getLte()).as(setting.name()).isEqualTo(setting.max());
        }
    }

    private static String fieldName(VoiceNumberSetting setting) {
        return setting.name().toLowerCase(Locale.ROOT);
    }

    private static FieldRules rulesOf(FieldDescriptor field) {
        return field.getOptions().getExtension(ValidateProto.field);
    }
}
