package gg.modl.minecraft.features.reporter;

import com.buf.validate.MessageOneofRule;
import com.buf.validate.StringRules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Message;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

final class WireRules {

    private WireRules() {
    }

    static List<String> violations(Message message) {
        List<String> violations = new ArrayList<>();
        for (Map.Entry<FieldDescriptor, Object> entry : message.getAllFields().entrySet()) {
            FieldDescriptor field = entry.getKey();
            if (field.isRepeated() || field.getJavaType() != FieldDescriptor.JavaType.STRING) continue;
            checkString(field, (String) entry.getValue(), violations);
        }
        Descriptor descriptor = message.getDescriptorForType();
        for (MessageOneofRule oneof : descriptor.getOptions().getExtension(ValidateProto.message).getOneofList()) {
            int present = 0;
            for (String name : oneof.getFieldsList()) {
                if (message.hasField(descriptor.findFieldByName(name))) present++;
            }
            if (present > 1 || (oneof.getRequired() && present == 0)) {
                violations.add("exactly one of " + oneof.getFieldsList() + " must be set");
            }
        }
        return violations;
    }

    private static void checkString(FieldDescriptor field, String value, List<String> violations) {
        StringRules rules = field.getOptions().getExtension(ValidateProto.field).getString();
        int length = value.codePointCount(0, value.length());
        if (rules.hasMinLen() && length < rules.getMinLen()) violations.add(field.getName() + " is too short");
        if (rules.hasMaxLen() && length > rules.getMaxLen()) violations.add(field.getName() + " is too long");
        if (rules.hasPattern() && !Pattern.compile(rules.getPattern()).matcher(value).find()) {
            violations.add(field.getName() + " does not match " + rules.getPattern());
        }
    }
}
