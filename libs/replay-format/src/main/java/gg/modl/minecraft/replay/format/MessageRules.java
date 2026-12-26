package gg.modl.minecraft.replay.format;

import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class MessageRules {
    private static final Set<FieldDescriptor.Type> RULED_TYPES =
            EnumSet.of(FieldDescriptor.Type.INT32, FieldDescriptor.Type.UINT32, FieldDescriptor.Type.SINT32);

    private final Descriptor descriptor;
    private final @Nullable FieldDescriptor[] fields;
    private final ValueRule[] values;
    private final @Nullable MessageRules[] messages;
    private final int implicitValues;
    private final Set<Integer> counted;

    private MessageRules(Descriptor descriptor, @Nullable FieldDescriptor[] fields, ValueRule[] values,
                         @Nullable MessageRules[] messages, int implicitValues, Set<Integer> counted) {
        this.descriptor = descriptor;
        this.fields = fields;
        this.values = values;
        this.messages = messages;
        this.implicitValues = implicitValues;
        this.counted = counted;
    }

    static Builder builder(Descriptor descriptor) {
        return new Builder(descriptor);
    }

    static MessageRules plain(Descriptor descriptor) {
        return builder(descriptor).build();
    }

    @Nullable FieldDescriptor field(int number) {
        return number < fields.length ? fields[number] : null;
    }

    ValueRule value(int number) {
        return values[number];
    }

    MessageRules message(int number) {
        MessageRules nested = messages[number];
        if (nested == null) throw new IllegalStateException(descriptor.getFullName() + " field " + number + " is not a message");
        return nested;
    }

    boolean counted(int number) {
        return counted.contains(number);
    }

    int implicitValues() {
        return implicitValues;
    }

    static int bit(int number) {
        return 1 << number;
    }

    static final class Builder {
        private final Descriptor descriptor;
        private final Map<Integer, ValueRule> values = new HashMap<>();
        private final Map<Integer, MessageRules> messages = new HashMap<>();
        private final Set<Integer> counted = new HashSet<>();

        private Builder(Descriptor descriptor) {
            this.descriptor = descriptor;
        }

        Builder value(int number, ValueRule rule) {
            FieldDescriptor field = declared(number);
            if (field.isRepeated() || !RULED_TYPES.contains(field.getType()) || number >= Integer.SIZE) {
                throw new IllegalArgumentException(field.getFullName() + " cannot carry a value rule");
            }
            values.put(number, rule);
            return this;
        }

        Builder message(int number, MessageRules rules) {
            FieldDescriptor field = declared(number);
            if (field.getJavaType() != FieldDescriptor.JavaType.MESSAGE || field.getMessageType() != rules.descriptor) {
                throw new IllegalArgumentException(field.getFullName() + " does not hold " + rules.descriptor.getFullName());
            }
            messages.put(number, rules);
            return this;
        }

        Builder counted(int number) {
            FieldDescriptor field = declared(number);
            if (!field.isRepeated() || field.getJavaType() != FieldDescriptor.JavaType.MESSAGE) {
                throw new IllegalArgumentException(field.getFullName() + " is not a list of messages");
            }
            counted.add(number);
            return this;
        }

        MessageRules build() {
            List<FieldDescriptor> declared = descriptor.getFields();
            int size = 1;
            for (FieldDescriptor field : declared) size = Math.max(size, field.getNumber() + 1);
            @Nullable FieldDescriptor[] fields = new FieldDescriptor[size];
            ValueRule[] valueRules = new ValueRule[size];
            Arrays.fill(valueRules, ValueRule.NONE);
            @Nullable MessageRules[] nested = new MessageRules[size];
            int implicitValues = 0;
            for (FieldDescriptor field : declared) {
                int number = field.getNumber();
                fields[number] = field;
                ValueRule rule = values.get(number);
                if (rule != null) {
                    valueRules[number] = rule;
                    if (!field.hasPresence()) implicitValues |= bit(number);
                }
                if (field.getJavaType() == FieldDescriptor.JavaType.MESSAGE) {
                    MessageRules chosen = messages.get(number);
                    nested[number] = chosen != null ? chosen : plain(field.getMessageType());
                }
            }
            return new MessageRules(descriptor, fields, valueRules, nested, implicitValues, new HashSet<>(counted));
        }

        private FieldDescriptor declared(int number) {
            FieldDescriptor field = descriptor.findFieldByNumber(number);
            if (field == null) throw new IllegalArgumentException(descriptor.getFullName() + " has no field " + number);
            return field;
        }
    }
}
