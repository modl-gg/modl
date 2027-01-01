package gg.modl.backend.infrastructure.overload;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class PublicPort {
    private volatile @Nullable CappedHttpProtocol protocol;

    void servedBy(CappedHttpProtocol server) {
        protocol = server;
    }

    public boolean isServing() {
        CappedHttpProtocol server = protocol;
        return server == null || server.isServing();
    }
}
