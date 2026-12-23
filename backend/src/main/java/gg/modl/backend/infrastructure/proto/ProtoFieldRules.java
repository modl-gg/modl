package gg.modl.backend.infrastructure.proto;

import com.buf.validate.FieldRules;
import com.buf.validate.Int32Rules;
import com.buf.validate.Int64Rules;
import com.buf.validate.RepeatedRules;
import com.buf.validate.StringRules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;

public final class ProtoFieldRules {
    private ProtoFieldRules() {
    }

    public static int maxLength(Descriptor message, String fieldName) {
        StringRules rules = rulesOf(message, fieldName).getString();
        require(rules.hasMaxLen(), message, fieldName, "max_len");
        return Math.toIntExact(rules.getMaxLen());
    }

    public static int maxItems(Descriptor message, String fieldName) {
        RepeatedRules rules = rulesOf(message, fieldName).getRepeated();
        require(rules.hasMaxItems(), message, fieldName, "max_items");
        return Math.toIntExact(rules.getMaxItems());
    }

    public static int minInt32(Descriptor message, String fieldName) {
        Int32Rules rules = rulesOf(message, fieldName).getInt32();
        require(rules.hasGte(), message, fieldName, "gte");
        return rules.getGte();
    }

    public static int maxInt32(Descriptor message, String fieldName) {
        Int32Rules rules = rulesOf(message, fieldName).getInt32();
        require(rules.hasLte(), message, fieldName, "lte");
        return rules.getLte();
    }

    public static long maxInt64(Descriptor message, String fieldName) {
        Int64Rules rules = rulesOf(message, fieldName).getInt64();
        require(rules.hasLte(), message, fieldName, "lte");
        return rules.getLte();
    }

    private static FieldRules rulesOf(Descriptor message, String fieldName) {
        FieldDescriptor field = message.findFieldByName(fieldName);
        if (field == null) {
            throw new IllegalArgumentException(message.getFullName() + " has no field " + fieldName);
        }
        return field.getOptions().getExtension(ValidateProto.field);
    }

    private static void require(boolean present, Descriptor message, String fieldName, String rule) {
        if (!present) {
            throw new IllegalStateException(message.getFullName() + "." + fieldName + " declares no " + rule + " rule");
        }
    }
}
