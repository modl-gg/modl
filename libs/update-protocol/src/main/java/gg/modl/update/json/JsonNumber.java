package gg.modl.update.json;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;

public final class JsonNumber extends Number {
    private static final long serialVersionUID = 1L;

    private final String text;
    private final BigDecimal value;

    JsonNumber(String text) {
        this.text = text;
        this.value = new BigDecimal(text);
    }

    String text() {
        return text;
    }

    boolean isExactLong() {
        try {
            value.longValueExact();
            return true;
        } catch (ArithmeticException e) {
            return false;
        }
    }

    @Override
    public int intValue() {
        return value.intValue();
    }

    @Override
    public long longValue() {
        return value.longValue();
    }

    @Override
    public float floatValue() {
        return value.floatValue();
    }

    @Override
    public double doubleValue() {
        return value.doubleValue();
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof JsonNumber && ((JsonNumber) other).text.equals(text);
    }

    @Override
    public int hashCode() {
        return text.hashCode();
    }

    @Override
    public String toString() {
        return text;
    }
}
