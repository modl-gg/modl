package gg.modl.backend.realtime.state;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.ByteBuffer;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class RealtimeFrameAssemblerTest {
    private static final int MAX = 1024;

    private final RealtimeFrameAssembler assembler = new RealtimeFrameAssembler();

    @Test
    void aWholeMessageIsCompleteAsDelivered() {
        assertThat(payloadOf(assembler.append(bytes(MAX, 1), true, MAX))).isEqualTo(filled(MAX, 1));
    }

    @Test
    void partsAreJoinedUpToTheLimit() {
        assertThat(assembler.append(bytes(600, 2), false, MAX)).isInstanceOf(RealtimeFrameAssembler.Incomplete.class);
        RealtimeFrameAssembler.Assembly last = assembler.append(bytes(MAX - 600, 3), true, MAX);

        byte[] expected = new byte[MAX];
        Arrays.fill(expected, 0, 600, (byte) 2);
        Arrays.fill(expected, 600, MAX, (byte) 3);
        assertThat(payloadOf(last)).isEqualTo(expected);
    }

    @Test
    void aMessageThatGrowsPastTheLimitIsTooLargeOnThePartThatCrossesIt() {
        assertThat(assembler.append(bytes(MAX, 1), false, MAX)).isInstanceOf(RealtimeFrameAssembler.Incomplete.class);

        assertThat(assembler.append(bytes(1, 1), true, MAX)).isInstanceOf(RealtimeFrameAssembler.TooLarge.class);
    }

    @Test
    void aSinglePartAboveTheLimitIsTooLarge() {
        assertThat(assembler.append(bytes(MAX + 1, 1), true, MAX)).isInstanceOf(RealtimeFrameAssembler.TooLarge.class);
    }

    @Test
    void theNextMessageStartsEmptyAfterACompleteOrTooLargeOne() {
        assembler.append(bytes(MAX, 1), false, MAX);
        assembler.append(bytes(MAX, 1), false, MAX);

        assertThat(payloadOf(assembler.append(bytes(10, 4), true, MAX))).isEqualTo(filled(10, 4));

        assembler.append(bytes(5, 5), false, MAX);
        assembler.append(bytes(5, 5), true, MAX);
        assertThat(payloadOf(assembler.append(bytes(7, 6), true, MAX))).isEqualTo(filled(7, 6));
    }

    private static byte[] payloadOf(RealtimeFrameAssembler.Assembly assembly) {
        assertThat(assembly).isInstanceOf(RealtimeFrameAssembler.Complete.class);
        ByteBuffer payload = ((RealtimeFrameAssembler.Complete) assembly).payload();
        byte[] bytes = new byte[payload.remaining()];
        payload.get(bytes);
        return bytes;
    }

    private static ByteBuffer bytes(int size, int value) {
        return ByteBuffer.wrap(filled(size, value));
    }

    private static byte[] filled(int size, int value) {
        byte[] bytes = new byte[size];
        Arrays.fill(bytes, (byte) value);
        return bytes;
    }
}
