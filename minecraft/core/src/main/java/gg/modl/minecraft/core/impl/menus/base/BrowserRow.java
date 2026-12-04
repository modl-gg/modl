package gg.modl.minecraft.core.impl.menus.base;

import org.jspecify.annotations.Nullable;

final class BrowserRow<T> {
    private final @Nullable T item;

    private BrowserRow(@Nullable T item) {
        this.item = item;
    }

    static <T> BrowserRow<T> of(T item) {
        return new BrowserRow<>(item);
    }

    static <T> BrowserRow<T> placeholder() {
        return new BrowserRow<>(null);
    }

    @Nullable T item() {
        return item;
    }
}
