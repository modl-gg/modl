package gg.modl.backend.ai.capability;

import gg.modl.backend.ai.http.AiResolvedScope;
import org.jspecify.annotations.Nullable;

public interface StoredEndpoint {
    StoredEndpoint NONE = new StoredEndpoint() {
        @Override
        public @Nullable String baseUrl() {
            return null;
        }

        @Override
        public @Nullable String apiKey() {
            return null;
        }

        @Override
        public @Nullable String model() {
            return null;
        }

        @Override
        public @Nullable AiResolvedScope resolvedScope() {
            return null;
        }
    };

    @Nullable
    String baseUrl();

    @Nullable
    String apiKey();

    @Nullable
    String model();

    @Nullable
    AiResolvedScope resolvedScope();
}
