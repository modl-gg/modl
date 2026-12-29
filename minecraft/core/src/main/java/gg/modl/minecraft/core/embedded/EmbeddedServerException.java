package gg.modl.minecraft.core.embedded;

import org.jspecify.annotations.Nullable;

public final class EmbeddedServerException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final FailureClass failureClass;

    public EmbeddedServerException(String message) {
        this(FailureClass.START, message, null);
    }

    public EmbeddedServerException(String message, @Nullable Throwable cause) {
        this(FailureClass.START, message, cause);
    }

    private EmbeddedServerException(FailureClass failureClass, String message, @Nullable Throwable cause) {
        super(message, cause);
        this.failureClass = failureClass;
    }

    public static EmbeddedServerException acquisition(String message, @Nullable Throwable cause) {
        return new EmbeddedServerException(FailureClass.ACQUISITION, message, cause);
    }

    static EmbeddedServerException host(String message, @Nullable Throwable cause) {
        return new EmbeddedServerException(FailureClass.HOST, message, cause);
    }

    public static EmbeddedServerException integrity(String message, @Nullable Throwable cause) {
        return new EmbeddedServerException(FailureClass.INTEGRITY, message, cause);
    }

    public boolean causedByTheHost() {
        return failureClass == FailureClass.HOST || failureClass == FailureClass.ACQUISITION || HostFault.isBehind(getCause());
    }

    FailureClass failureClass() {
        return failureClass;
    }

    static FailureClass classOf(Throwable failure) {
        return failure instanceof EmbeddedServerException ? ((EmbeddedServerException) failure).failureClass : FailureClass.START;
    }
}
