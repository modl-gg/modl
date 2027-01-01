package gg.modl.backend.infrastructure.overload;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Descriptors.FieldDescriptor.JavaType;
import com.google.protobuf.WireFormat;
import java.io.IOException;
import java.io.InputStream;
import org.jspecify.annotations.Nullable;

final class ProtoValues {
    private static final int MAX_DEPTH = 100;

    private final CodedInputStream input;
    private final int maxValues;
    private int values;

    private ProtoValues(CodedInputStream input, int maxValues) {
        this.input = input;
        this.maxValues = maxValues;
    }

    static int count(InputStream body, Descriptor message, int maxValues) throws IOException {
        ProtoValues counted = new ProtoValues(CodedInputStream.newInstance(body), maxValues);
        counted.message(message, 0);
        return counted.values;
    }

    private void message(Descriptor message, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw RequestBodyRefusedException.malformed();
        }
        for (int tag = input.readTag(); tag != 0; tag = input.readTag()) {
            countOne();
            refuseGroup(tag);
            Descriptor nested = nestedMessage(message, tag);
            if (nested == null) {
                input.skipField(tag);
            } else {
                int outer = input.pushLimit(input.readRawVarint32());
                message(nested, depth + 1);
                input.checkLastTagWas(0);
                input.popLimit(outer);
            }
        }
    }

    private static void refuseGroup(int tag) throws IOException {
        int wireType = WireFormat.getTagWireType(tag);
        if (wireType == WireFormat.WIRETYPE_START_GROUP || wireType == WireFormat.WIRETYPE_END_GROUP) {
            throw RequestBodyRefusedException.malformed();
        }
    }

    private static @Nullable Descriptor nestedMessage(Descriptor message, int tag) {
        if (WireFormat.getTagWireType(tag) != WireFormat.WIRETYPE_LENGTH_DELIMITED) {
            return null;
        }
        FieldDescriptor field = message.findFieldByNumber(WireFormat.getTagFieldNumber(tag));
        return field != null && field.getJavaType() == JavaType.MESSAGE ? field.getMessageType() : null;
    }

    private void countOne() throws IOException {
        values++;
        if (values > maxValues) {
            throw RequestBodyRefusedException.tooManyValues(maxValues);
        }
    }
}
