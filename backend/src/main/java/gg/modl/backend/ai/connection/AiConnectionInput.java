package gg.modl.backend.ai.connection;

import org.jspecify.annotations.Nullable;

public record AiConnectionInput(@Nullable String baseUrl, @Nullable String apiKey, @Nullable String model, boolean activate,
                                @Nullable String liveModel, @Nullable AiTokenPrices prices, @Nullable AiTokenPrices livePrices) {
    public AiConnectionInput(@Nullable String baseUrl, @Nullable String apiKey, @Nullable String model, boolean activate) {
        this(baseUrl, apiKey, model, activate, null, null, null);
    }

    @Override
    public String toString() {
        return "AiConnectionInput[baseUrl=" + baseUrl + ", apiKey=" + (apiKey == null ? "absent" : "given") + ", model=" + model
            + ", activate=" + activate + ", liveModel=" + liveModel + "]";
    }
}
