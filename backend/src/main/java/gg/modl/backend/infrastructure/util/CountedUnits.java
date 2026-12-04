package gg.modl.backend.infrastructure.util;

import lombok.experimental.UtilityClass;

@UtilityClass
public class CountedUnits {

    public String describe(long amount, String unit) {
        return amount + " " + unit + (amount == 1 ? "" : "s");
    }

    public String days(long amount) {
        return describe(amount, "day");
    }
}
