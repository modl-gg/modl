package gg.modl.minecraft.core.boot;

public final class UnmetPrerequisiteException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final transient StartupFailure failure;

    public UnmetPrerequisiteException(StartupFailure failure) {
        super(failure.getReason());
        this.failure = failure;
    }

    public StartupFailure failure() {
        return failure;
    }
}
