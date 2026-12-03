package io.github._4drian3d.signedvelocity.common.queue;

import io.github._4drian3d.signedvelocity.shared.types.ResultType;
import org.jspecify.annotations.Nullable;

public final class SignedResult {
    private static final SignedResult CANCEL = new SignedResult(ResultType.CANCEL, null, null);
    private static final SignedResult ALLOWED = new SignedResult(ResultType.ALLOWED, null, null);

    private final ResultType type;
    private final @Nullable String message;
    private final @Nullable String key;

    private SignedResult(final ResultType type, final @Nullable String message, final @Nullable String key) {
        this.type = type;
        this.message = message;
        this.key = key;
    }

    public @Nullable String message() {
        return this.message;
    }

    public boolean cancelled() {
        return this.type == ResultType.CANCEL;
    }

    public @Nullable String toModify() {
        return this.message;
    }

    public @Nullable String key() {
        return this.key;
    }

    public boolean answers(final String expectedKey) {
        return this.key == null || this.key.equals(expectedKey);
    }

    public SignedResult forKey(final @Nullable String verdictKey) {
        return new SignedResult(this.type, this.message, verdictKey);
    }

    public static SignedResult cancel() {
        return CANCEL;
    }

    public static SignedResult allowed() {
        return ALLOWED;
    }

    public static SignedResult modify(final String message) {
        return new SignedResult(ResultType.MODIFY, message, null);
    }
}
