package gg.modl.backend.realtime.support;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.socket.WebSocketSession;

public final class RealtimeSockets {
    private RealtimeSockets() {
    }

    public static WebSocketSession open(String id) {
        return socket(id, true);
    }

    public static WebSocketSession socket(String id, boolean open) {
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn(id);
        when(socket.isOpen()).thenReturn(open);
        when(socket.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        return socket;
    }
}
