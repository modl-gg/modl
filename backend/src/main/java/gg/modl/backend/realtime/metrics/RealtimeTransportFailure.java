package gg.modl.backend.realtime.metrics;

import java.io.EOFException;
import java.io.IOException;
import java.net.SocketException;
import java.nio.channels.ClosedChannelException;
import java.util.List;
import java.util.Locale;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum RealtimeTransportFailure {
    PEER_GONE("peer_gone"),
    UNEXPECTED("unexpected");

    private static final int MAX_CAUSE_DEPTH = 16;
    private static final List<Class<? extends Throwable>> PEER_GONE_TYPES =
        List.of(ClosedChannelException.class, EOFException.class, SocketException.class);
    private static final List<String> PEER_GONE_MESSAGES = List.of("broken pipe", "connection reset");

    private final String tag;

    public static RealtimeTransportFailure of(Throwable exception) {
        Throwable current = exception;
        for (int depth = 0; current != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (meansPeerGone(current)) {
                return PEER_GONE;
            }
            current = current.getCause();
        }
        return UNEXPECTED;
    }

    private static boolean meansPeerGone(Throwable exception) {
        if (PEER_GONE_TYPES.stream().anyMatch(type -> type.isInstance(exception))) {
            return true;
        }
        String message = exception.getMessage();
        if (!(exception instanceof IOException) || message == null) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        return PEER_GONE_MESSAGES.stream().anyMatch(lower::contains);
    }
}
