package dev.simplix.cirrus;

import dev.simplix.cirrus.service.CirrusServiceRegistry;
import java.util.Locale;
import java.util.Objects;

public class Cirrus {

    private static final Locale DEFAULT_LOCALE = Locale.ENGLISH;

    public static <T> void registerService(Class<T> clazz, T implementation) {
        CirrusServiceRegistry.register(clazz, implementation);
    }

    public static <T> T service(Class<T> clazz) {
        return CirrusServiceRegistry.require(clazz);
    }

    public static Locale defaultLocale() {
        return Objects.requireNonNull(DEFAULT_LOCALE, "DEFAULT_LOCALE must not be null");
    }
}
