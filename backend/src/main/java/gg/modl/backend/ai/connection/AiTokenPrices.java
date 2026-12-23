package gg.modl.backend.ai.connection;

import org.jspecify.annotations.Nullable;

public record AiTokenPrices(@Nullable Double inputPerMillionTokens, @Nullable Double outputPerMillionTokens) {
    public static final double MAX_PRICE = 1_000_000;

    public boolean empty() {
        return inputPerMillionTokens == null && outputPerMillionTokens == null;
    }

    public boolean valid() {
        return validPrice(inputPerMillionTokens) && validPrice(outputPerMillionTokens);
    }

    private static boolean validPrice(@Nullable Double price) {
        return price == null || (Double.isFinite(price) && price >= 0 && price <= MAX_PRICE);
    }
}
