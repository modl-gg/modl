package gg.modl.backend.infrastructure.overload;

import org.apache.coyote.http11.AbstractHttp11Protocol;

final class ChunkedBodies {
    private static final String END = "\r\n";

    private ChunkedBodies() {
    }

    static void withoutExtras(AbstractHttp11Protocol<?> protocol) {
        protocol.setMaxExtensionSize(0);
        protocol.setMaxTrailerSize(END.length());
    }
}
