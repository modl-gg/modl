package gg.modl.backend.infrastructure.overload;

import com.buf.validate.FieldRules;
import com.buf.validate.MapRules;
import com.buf.validate.RepeatedRules;
import com.buf.validate.StringRules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;
import java.util.TreeSet;

final class LargestMessage {
    private static final int BYTES_PER_CHARACTER = 3;
    private static final int SCALAR_BYTES = 32;
    private static final int PUNCTUATION_BYTES = 8;
    private static final int UUID_BYTES = 36;

    private final Set<String> unbounded = new TreeSet<>();
    private final Deque<Descriptor> enclosing = new ArrayDeque<>();

    record Size(long bytes, long values) {
        private static final Size NOTHING = new Size(0, 0);

        private Size plus(Size other) {
            return new Size(bytes + other.bytes, values + other.values);
        }

        private Size times(long count) {
            return new Size(bytes * count, values * count);
        }
    }

    Set<String> unboundedFields() {
        return unbounded;
    }

    Size of(Descriptor message) {
        if (enclosing.contains(message) || message.getFullName().startsWith("google.protobuf.")) {
            unbounded.add(message.getFullName());
            return Size.NOTHING;
        }
        enclosing.push(message);
        Size total = new Size(PUNCTUATION_BYTES, 1);
        for (FieldDescriptor field : message.getFields()) {
            total = total.plus(new Size(field.getJsonName().length() + PUNCTUATION_BYTES, 0)).plus(of(field));
        }
        enclosing.pop();
        return total;
    }

    private Size of(FieldDescriptor field) {
        FieldRules rules = field.getOptions().getExtension(ValidateProto.field);
        if (field.isMapField()) {
            MapRules map = rules.getMap();
            FieldDescriptor key = field.getMessageType().findFieldByNumber(1);
            FieldDescriptor value = field.getMessageType().findFieldByNumber(2);
            return one(key, map.getKeys(), field).plus(one(value, map.getValues(), field))
                .times(counted(map.hasMaxPairs(), map.getMaxPairs(), field)).plus(new Size(0, 1));
        }
        if (field.isRepeated()) {
            RepeatedRules repeated = rules.getRepeated();
            return one(field, repeated.getItems(), field)
                .times(counted(repeated.hasMaxItems(), repeated.getMaxItems(), field)).plus(new Size(0, 1));
        }
        return one(field, rules, field);
    }

    private long counted(boolean bounded, long count, FieldDescriptor field) {
        if (!bounded) {
            unbounded.add(field.getFullName() + " []");
        }
        return bounded ? count : 1;
    }

    private Size one(FieldDescriptor type, FieldRules rules, FieldDescriptor named) {
        return switch (type.getJavaType()) {
            case MESSAGE -> of(type.getMessageType());
            case STRING -> new Size(stringBytes(rules, named), 1);
            case BYTE_STRING -> {
                if (!rules.getBytes().hasMaxLen()) {
                    unbounded.add(named.getFullName());
                }
                yield new Size(rules.getBytes().getMaxLen(), 1);
            }
            default -> new Size(SCALAR_BYTES, 1);
        };
    }

    private long stringBytes(FieldRules field, FieldDescriptor named) {
        StringRules rules = field.getString();
        if (rules.getUuid()) {
            return UUID_BYTES + PUNCTUATION_BYTES;
        }
        if (rules.hasMaxLen()) {
            return rules.getMaxLen() * BYTES_PER_CHARACTER + PUNCTUATION_BYTES;
        }
        if (rules.hasMaxBytes()) {
            return rules.getMaxBytes() + PUNCTUATION_BYTES;
        }
        if (rules.getInCount() > 0) {
            return rules.getInList().stream().mapToLong(String::length).max().orElse(0) + PUNCTUATION_BYTES;
        }
        unbounded.add(named.getFullName());
        return 0;
    }
}
