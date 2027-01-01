package gg.modl.backend.realtime.metrics;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.slf4j.event.Level;

@Getter
@RequiredArgsConstructor
public enum RealtimeRejectReason {
    DISABLED("disabled", Level.DEBUG),
    HANDSHAKE_TIMEOUT("handshake_timeout", Level.DEBUG),
    RATE_LIMITED("rate_limited", Level.DEBUG),
    TERMINAL_FORCE_EVICT("terminal_force_evict", Level.DEBUG),
    SERVER_KEY_REVOKED("server_key_revoked", Level.DEBUG),
    NETWORK_FULL("network_full", Level.DEBUG),
    ACCOUNT_FULL("account_full", Level.DEBUG),
    MISSING_CLIENT_HELLO("missing_client_hello", Level.INFO),
    MALFORMED_FRAME("malformed_frame", Level.WARN),
    OVERSIZED_FRAME("oversized_frame", Level.WARN),
    TEXT_FRAME("text_frame", Level.WARN),
    UNSUPPORTED_PROTOCOL("unsupported_protocol", Level.WARN),
    DUPLICATE_CLIENT_HELLO("duplicate_client_hello", Level.WARN),
    UNSUPPORTED_MESSAGE("unsupported_message", Level.WARN),
    NETWORK_ROLE("network_role", Level.WARN);

    private final String tag;
    private final Level level;
}
