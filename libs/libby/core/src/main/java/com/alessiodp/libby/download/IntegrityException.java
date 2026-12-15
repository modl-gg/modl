package com.alessiodp.libby.download;

import java.io.IOException;

public final class IntegrityException extends IOException {
    IntegrityException(String message) {
        super(message);
    }

    IntegrityException(String message, IOException cause) {
        super(message, cause);
    }
}
