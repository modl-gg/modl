package gg.modl.minecraft.modded.util;

import org.jspecify.annotations.Nullable;

import java.util.function.BooleanSupplier;

public final class Scoped<T> {
    private @Nullable T current;

    public @Nullable T current() {
        return current;
    }

    public boolean during(T value, BooleanSupplier action) {
        T outer = current;
        current = value;
        try {
            return action.getAsBoolean();
        } finally {
            current = outer;
        }
    }
}
