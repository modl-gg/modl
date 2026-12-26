package gg.modl.minecraft.core.network.link;

import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.ServerHello;
import gg.modl.proto.modl.v1.Topic;
import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FakeMemberHub extends WebSocketServer {
    static final long WAIT_SECONDS = 20;

    private static final Set<PayloadCase> FRAMES = EnumSet.of(PayloadCase.MEMBER_ACTION, PayloadCase.VOICE_BUFFER_ANSWER);

    private final List<Topic> acceptedTopics;
    private final CountDownLatch started = new CountDownLatch(1);
    private final BlockingQueue<WebSocket> members = new LinkedBlockingQueue<>();
    private final BlockingQueue<RealtimeEnvelope> frames = new LinkedBlockingQueue<>();
    private final BlockingQueue<Integer> playerCounts = new LinkedBlockingQueue<>();

    private FakeMemberHub(List<Topic> acceptedTopics) {
        super(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
        this.acceptedTopics = acceptedTopics;
    }

    static FakeMemberHub started(Topic... acceptedTopics) throws InterruptedException {
        FakeMemberHub hub = new FakeMemberHub(Arrays.asList(acceptedTopics));
        hub.setReuseAddr(true);
        hub.start();
        assertTrue(hub.started.await(WAIT_SECONDS, TimeUnit.SECONDS));
        return hub;
    }

    String origin() {
        return "http://127.0.0.1:" + getPort();
    }

    WebSocket nextMember() throws InterruptedException {
        WebSocket member = members.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertNotNull(member, "the member never connected");
        return member;
    }

    boolean connectsWithin(long millis) throws InterruptedException {
        return members.poll(millis, TimeUnit.MILLISECONDS) != null;
    }

    RealtimeEnvelope nextFrame() throws InterruptedException {
        RealtimeEnvelope frame = frames.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertNotNull(frame, "the member never sent an action or an answer");
        return frame;
    }

    int nextPlayerCount() throws InterruptedException {
        Integer count = playerCounts.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertNotNull(count, "the member never reported its player count");
        return count;
    }

    static void send(WebSocket member, RealtimeEnvelope.Builder envelope) {
        member.send(envelope.setProtocolVersion(1).build().toByteArray());
    }

    @Override
    public void onOpen(WebSocket socket, ClientHandshake handshake) {
    }

    @Override
    public void onClose(WebSocket socket, int code, String reason, boolean remote) {
    }

    @Override
    public void onMessage(WebSocket socket, String message) {
    }

    @Override
    public void onMessage(WebSocket socket, ByteBuffer message) {
        RealtimeEnvelope envelope;
        try {
            envelope = RealtimeEnvelope.parseFrom(message);
        } catch (Exception malformed) {
            return;
        }
        if (FRAMES.contains(envelope.getPayloadCase())) frames.add(envelope);
        if (envelope.hasHostedPlayers()) playerCounts.add(envelope.getHostedPlayers().getOnlineCount());
        if (envelope.getPayloadCase() != PayloadCase.CLIENT_HELLO) return;
        send(socket, RealtimeEnvelope.newBuilder().setServerHello(ServerHello.newBuilder().setProtocolVersion(1)
                .setConnectionId("member").addAllAcceptedTopics(acceptedTopics)));
        members.add(socket);
    }

    @Override
    public void onError(WebSocket socket, Exception exception) {
    }

    @Override
    public void onStart() {
        started.countDown();
    }
}
