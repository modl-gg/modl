package gg.modl.backend.support;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

final class HttpServerExtension implements BeforeAllCallback {
    @Override
    public void beforeAll(ExtensionContext context) {
        InProcessServer.get();
    }
}
