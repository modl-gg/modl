package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.protobuf.ListValue;
import com.google.protobuf.Message;
import com.google.protobuf.Struct;
import com.google.protobuf.UnknownFieldSet;
import com.google.protobuf.Value;
import gg.modl.proto.modl.v1.SyncOnlinePlayer;
import gg.modl.proto.modl.v1.SyncRequest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ProtoValuesTest {
    private static final int MAX_VALUES = 1_000;

    @Test
    void emptyMessagesAreCounted() {
        Struct bomb = Struct.newBuilder()
            .putFields("a", Value.newBuilder()
                .setListValue(ListValue.newBuilder().addAllValues(Collections.nCopies(MAX_VALUES, Value.getDefaultInstance())))
                .build())
            .build();

        assertRefused(bomb, HttpStatus.CONTENT_TOO_LARGE);
    }

    @Test
    void anOrdinarySyncPasses() throws IOException {
        SyncRequest sync = SyncRequest.newBuilder()
            .setServerName("lobby")
            .addOnlinePlayers(SyncOnlinePlayer.newBuilder().setUuid("uuid").setUsername("byteful"))
            .build();

        assertThat(count(sync)).isEqualTo(4);
    }

    @Test
    void deepNestingIsRefused() {
        Value nested = Value.getDefaultInstance();
        for (int depth = 0; depth < MAX_VALUES / 4; depth++) {
            nested = Value.newBuilder().setListValue(ListValue.newBuilder().addValues(nested)).build();
        }

        assertRefused(nested, HttpStatus.BAD_REQUEST);
    }

    @Test
    void unknownGroupsAreRefusedBecauseTheirContentIsKept() {
        UnknownFieldSet inside = UnknownFieldSet.newBuilder()
            .addField(1, UnknownFieldSet.Field.newBuilder().addVarint(1).build())
            .build();
        Message group = SyncRequest.newBuilder()
            .setUnknownFields(UnknownFieldSet.newBuilder()
                .addField(5_000, UnknownFieldSet.Field.newBuilder().addGroup(inside).build())
                .build())
            .build();

        assertRefused(group, HttpStatus.BAD_REQUEST);
    }

    private static void assertRefused(Message message, HttpStatus status) {
        assertThatThrownBy(() -> count(message)).isInstanceOfSatisfying(RequestBodyRefusedException.class,
            refusal -> assertThat(refusal.status()).isEqualTo(status));
    }

    private static int count(Message message) throws IOException {
        return ProtoValues.count(new ByteArrayInputStream(message.toByteArray()), message.getDescriptorForType(), MAX_VALUES);
    }
}
