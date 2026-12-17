package gg.modl.minecraft.replay.format;

import java.util.Arrays;

final class ReferenceShape {
    static final ReferenceShape NONE = new ReferenceShape(0, 0, 0, new ReferenceShape[0]);

    private final int stringFields;
    private final int blockStateFields;
    private final int presentWithoutTag;
    private final ReferenceShape[] messages;

    private ReferenceShape(int stringFields, int blockStateFields, int presentWithoutTag, ReferenceShape[] messages) {
        this.stringFields = stringFields;
        this.blockStateFields = blockStateFields;
        this.presentWithoutTag = presentWithoutTag;
        this.messages = messages;
    }

    static Builder builder() {
        return new Builder();
    }

    boolean isString(int field) {
        return has(stringFields, field);
    }

    boolean isBlockState(int field) {
        return has(blockStateFields, field);
    }

    int presentWithoutTag() {
        return presentWithoutTag;
    }

    boolean hasMessage(int field) {
        return message(field) != NONE;
    }

    ReferenceShape message(int field) {
        return field < messages.length ? messages[field] : NONE;
    }

    static int bit(int field) {
        return field < Integer.SIZE ? 1 << field : 0;
    }

    private static boolean has(int fields, int field) {
        return (fields & bit(field)) != 0;
    }

    static final class Builder {
        private int stringFields;
        private int blockStateFields;
        private int presentWithoutTag;
        private ReferenceShape[] messages = new ReferenceShape[0];

        private Builder() {
        }

        Builder string(int field) {
            stringFields |= referenceBit(field);
            presentWithoutTag |= referenceBit(field);
            return this;
        }

        Builder blockState(int field) {
            blockStateFields |= referenceBit(field);
            presentWithoutTag |= referenceBit(field);
            return this;
        }

        Builder optionalBlockState(int field) {
            blockStateFields |= referenceBit(field);
            return this;
        }

        private static int referenceBit(int field) {
            if (field <= 0 || field >= Integer.SIZE) throw new IllegalArgumentException("reference field " + field + " out of range");
            return bit(field);
        }

        Builder message(int field, ReferenceShape shape) {
            if (field >= messages.length) {
                int previous = messages.length;
                messages = Arrays.copyOf(messages, field + 1);
                Arrays.fill(messages, previous, messages.length, NONE);
            }
            messages[field] = shape;
            return this;
        }

        ReferenceShape build() {
            return new ReferenceShape(stringFields, blockStateFields, presentWithoutTag, messages.clone());
        }
    }
}
