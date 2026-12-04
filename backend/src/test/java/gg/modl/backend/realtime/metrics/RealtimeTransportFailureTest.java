package gg.modl.backend.realtime.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.EOFException;
import java.io.IOException;
import java.net.SocketException;
import java.nio.channels.AsynchronousCloseException;
import java.nio.channels.ClosedChannelException;
import org.junit.jupiter.api.Test;

class RealtimeTransportFailureTest {

    @Test
    void aClosedChannelMeansThePeerIsGone() {
        assertEquals(RealtimeTransportFailure.PEER_GONE, RealtimeTransportFailure.of(new ClosedChannelException()));
        assertEquals(RealtimeTransportFailure.PEER_GONE, RealtimeTransportFailure.of(new AsynchronousCloseException()));
    }

    @Test
    void aWrappedClosedChannelMeansThePeerIsGone() {
        IOException tomcatSendFailure = new IOException(new ClosedChannelException());

        assertEquals(RealtimeTransportFailure.PEER_GONE, RealtimeTransportFailure.of(tomcatSendFailure));
    }

    @Test
    void anEndOfStreamMeansThePeerIsGone() {
        assertEquals(RealtimeTransportFailure.PEER_GONE, RealtimeTransportFailure.of(new EOFException()));
    }

    @Test
    void aResetOrBrokenPipeMeansThePeerIsGone() {
        assertEquals(RealtimeTransportFailure.PEER_GONE, RealtimeTransportFailure.of(new SocketException("Connection reset")));
        assertEquals(RealtimeTransportFailure.PEER_GONE, RealtimeTransportFailure.of(new IOException("Broken pipe")));
        assertEquals(RealtimeTransportFailure.PEER_GONE, RealtimeTransportFailure.of(new IOException("Connection reset by peer")));
    }

    @Test
    void otherFailuresAreUnexpected() {
        assertEquals(RealtimeTransportFailure.UNEXPECTED, RealtimeTransportFailure.of(new IllegalStateException("broken pipe")));
        assertEquals(RealtimeTransportFailure.UNEXPECTED, RealtimeTransportFailure.of(new IOException("frame encoder failed")));
        assertEquals(RealtimeTransportFailure.UNEXPECTED, RealtimeTransportFailure.of(new RuntimeException(new IllegalArgumentException())));
    }

    @Test
    void aCyclicCauseChainEnds() {
        IOException first = new IOException("first");
        IOException second = new IOException("second", first);
        first.initCause(second);

        assertEquals(RealtimeTransportFailure.UNEXPECTED, RealtimeTransportFailure.of(first));
    }
}
