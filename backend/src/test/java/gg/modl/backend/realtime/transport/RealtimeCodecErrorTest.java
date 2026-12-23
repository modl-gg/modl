package gg.modl.backend.realtime.transport;

import com.google.protobuf.InvalidProtocolBufferException;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.proto.modl.v1.ErrorCode;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.BinaryMessage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealtimeCodecErrorTest {
    private static final Instant NOW = Instant.parse("2026-11-22T12:00:00.250Z");
    private final RealtimeCodec codec = new RealtimeCodec(new RealtimeProperties(), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void framesAreStampedWithTheInjectedClock() throws InvalidProtocolBufferException {
        RealtimeEnvelope hello = parse(codec.serverHello("connection", List.of()));
        RealtimeEnvelope heartbeat = parse(codec.heartbeatWithoutEventId(1));

        assertEquals(NOW.toString(), hello.getServerHello().getServerTime());
        assertEquals(NOW.getEpochSecond(), hello.getTimestamp().getSeconds());
        assertEquals(NOW.getNano(), hello.getTimestamp().getNanos());
        assertEquals(NOW.getEpochSecond(), heartbeat.getTimestamp().getSeconds());
        assertEquals(NOW.getNano(), heartbeat.getTimestamp().getNanos());
    }

    @Test
    void aHeartbeatCarriesNoEventIdSoClientsDoNotAcknowledgeIt() throws InvalidProtocolBufferException {
        RealtimeEnvelope heartbeat = parse(codec.heartbeatWithoutEventId(7));

        assertTrue(heartbeat.hasHeartbeat());
        assertEquals(7, heartbeat.getHeartbeat().getSequence());
        assertEquals("", heartbeat.getEventId());
    }

    @Test
    void aVersionMismatchCarriesTheServerVersionAsItsOwnField() throws InvalidProtocolBufferException {
        RealtimeEnvelope envelope = parse(codec.versionMismatch("Version mismatch: modl server 9.0.1", "9.0.1"));

        assertEquals(ErrorCode.ERROR_CODE_VERSION_MISMATCH, envelope.getError().getCode());
        assertEquals("9.0.1", envelope.getError().getServerVersion());
    }

    @Test
    void otherErrorsCarryNoServerVersion() throws InvalidProtocolBufferException {
        RealtimeEnvelope envelope = parse(codec.error(ErrorCode.ERROR_CODE_FORBIDDEN, "This server may not send that network message"));

        assertEquals(ErrorCode.ERROR_CODE_FORBIDDEN, envelope.getError().getCode());
        assertFalse(envelope.getError().hasServerVersion());
    }

    private static RealtimeEnvelope parse(BinaryMessage message) throws InvalidProtocolBufferException {
        return RealtimeEnvelope.parseFrom(message.getPayload());
    }
}
