package gg.modl.minecraft.replay.format;

import com.google.protobuf.ByteString;
import com.google.protobuf.CodedInputStream;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.WireFormat;

import java.io.IOException;

final class FieldWalk {
    private static final String MALFORMED_FIELD = "malformed field";

    private final ReplayTables tables;
    private int snapshotEntries;

    FieldWalk(ReplayTables tables) {
        this.tables = tables;
    }

    void nested(CodedInputStream body, MessageRules rules) throws IOException {
        int outer = body.pushLimit(body.readRawVarint32());
        int seen = 0;
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            seen |= field(body, rules, tag);
        }
        finish(rules, seen);
        body.popLimit(outer);
    }

    int field(CodedInputStream body, MessageRules rules, int tag) throws IOException {
        int number = WireFormat.getTagFieldNumber(tag);
        int wireType = WireFormat.getTagWireType(tag);
        FieldDescriptor field = rules.field(number);
        if (field == null) {
            skipUnknown(body, tag);
            return 0;
        }
        if (field.isPackable() && wireType == WireFormat.WIRETYPE_LENGTH_DELIMITED) {
            packed(body, field.getLiteType().getWireType());
            return 0;
        }
        if (wireType != field.getLiteType().getWireType()) throw problem(MALFORMED_FIELD);
        switch (field.getJavaType()) {
            case MESSAGE:
                if (rules.counted(number) && ++snapshotEntries > ReplayLimits.MAX_SNAPSHOT_ENTRIES) throw problem("too many snapshot entries");
                nested(body, rules.message(number));
                return 0;
            case STRING:
                text(body);
                return 0;
            default:
                return value(body, rules, field, tag);
        }
    }

    void finish(MessageRules rules, int seen) throws ReplayFormatException {
        int absent = rules.implicitValues() & ~seen;
        for (int number = 0; absent != 0; number++) {
            if ((absent & MessageRules.bit(number)) == 0) continue;
            rules.value(number).require(0, tables);
            absent &= ~MessageRules.bit(number);
        }
    }

    static String text(CodedInputStream body) throws IOException {
        ByteString bytes = body.readBytes();
        if (!bytes.isValidUtf8()) throw problem("invalid text");
        return bytes.toStringUtf8();
    }

    private int value(CodedInputStream body, MessageRules rules, FieldDescriptor field, int tag) throws IOException {
        ValueRule rule = rules.value(field.getNumber());
        if (rule == ValueRule.NONE) {
            body.skipField(tag);
            return 0;
        }
        rule.require(read(body, field), tables);
        return MessageRules.bit(field.getNumber());
    }

    private static int read(CodedInputStream body, FieldDescriptor field) throws IOException {
        switch (field.getType()) {
            case SINT32:
                return body.readSInt32();
            case INT32:
                return body.readInt32();
            default:
                return body.readUInt32();
        }
    }

    private static void packed(CodedInputStream body, int wireType) throws IOException {
        int outer = body.pushLimit(body.readRawVarint32());
        while (!body.isAtEnd()) {
            if (wireType == WireFormat.WIRETYPE_VARINT) body.readRawVarint64();
            else if (wireType == WireFormat.WIRETYPE_FIXED32) body.readRawLittleEndian32();
            else body.readRawLittleEndian64();
        }
        body.popLimit(outer);
    }

    private static void skipUnknown(CodedInputStream body, int tag) throws IOException {
        int wireType = WireFormat.getTagWireType(tag);
        if (wireType == WireFormat.WIRETYPE_START_GROUP || wireType == WireFormat.WIRETYPE_END_GROUP) throw problem(MALFORMED_FIELD);
        body.skipField(tag);
    }

    private static ReplayFormatException problem(String problem) {
        return new ReplayFormatException(problem);
    }
}
