package gg.modl.proto.contracts;

import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import gg.modl.proto.modl.v1.PendingStatWipe;
import gg.modl.proto.modl.v1.SyncPendingStatWipe;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PendingStatWipeShapeTest {

    @Test
    void theLoginAndRealtimeStatWipesShareOneShape() {
        assertEquals(shape(PendingStatWipe.getDescriptor()), shape(SyncPendingStatWipe.getDescriptor()));
    }

    private static List<String> shape(Descriptor message) {
        return message.getFields().stream()
            .map(PendingStatWipeShapeTest::describe)
            .collect(Collectors.toList());
    }

    private static String describe(FieldDescriptor field) {
        return field.getNumber() + " " + field.getName() + " " + field.getJsonName() + " " + field.getType()
            + " " + field.isRepeated() + " " + field.hasPresence();
    }
}
