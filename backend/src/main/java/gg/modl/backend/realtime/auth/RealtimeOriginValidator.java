package gg.modl.backend.realtime.auth;

import gg.modl.backend.infrastructure.web.HttpOrigin;
import gg.modl.backend.infrastructure.web.SameOriginPolicy;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RealtimeOriginValidator {
    private final SameOriginPolicy sameOriginPolicy;

    public boolean isAllowedPanelOrigin(@Nullable String origin, @Nullable HttpOrigin requestOrigin) {
        return requestOrigin != null && sameOriginPolicy.isTrustedOrigin(origin, requestOrigin);
    }
}
