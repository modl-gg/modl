package gg.modl.backend.realtime.auth;

import gg.modl.proto.modl.v1.ErrorCode;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import gg.modl.update.version.CompatibilityHeaders;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public class RealtimeAuthenticationException extends Exception {
    private static final String PLUGIN_VERSION_REQUIRED_REASON =
        CompatibilityHeaders.PLUGIN_VERSION_REQUIRED_CODE + ": the handshake must carry " + CompatibilityHeaders.PLUGIN_VERSION;

    private final ErrorCode errorCode;
    private final String message;
    private final RealtimeCloseCode closeCode;
    private final @Nullable String serverVersion;

    public RealtimeAuthenticationException(ErrorCode errorCode, String message) {
        this(errorCode, message, RealtimeCloseCode.REALTIME_CLOSE_CODE_AUTHENTICATION_FAILED, null);
    }

    private RealtimeAuthenticationException(ErrorCode errorCode, String message, RealtimeCloseCode closeCode,
                                            @Nullable String serverVersion) {
        super(message);
        this.errorCode = errorCode;
        this.message = message;
        this.closeCode = closeCode;
        this.serverVersion = serverVersion;
    }

    public String userMessage() {
        return message;
    }

    public static RealtimeAuthenticationException versionMismatch(String message, String serverVersion) {
        return new RealtimeAuthenticationException(ErrorCode.ERROR_CODE_VERSION_MISMATCH, message,
            RealtimeCloseCode.REALTIME_CLOSE_CODE_VERSION_MISMATCH, serverVersion);
    }

    public static RealtimeAuthenticationException pluginVersionRequired() {
        return new RealtimeAuthenticationException(ErrorCode.ERROR_CODE_UNSUPPORTED_PROTOCOL, PLUGIN_VERSION_REQUIRED_REASON,
            RealtimeCloseCode.REALTIME_CLOSE_CODE_UNSUPPORTED_PROTOCOL, null);
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public RealtimeCloseCode closeCode() {
        return closeCode;
    }

    public Optional<String> serverVersion() {
        return Optional.ofNullable(serverVersion);
    }
}
