package gg.modl.minecraft.core.service.sync;

import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

@EqualsAndHashCode
@ToString
public final class StatWipeConditions {
    public static final StatWipeConditions NO_SERVERS = of(Collections.emptyList());

    private final List<String> values;

    private StatWipeConditions(List<String> values) {
        this.values = values;
    }

    public static StatWipeConditions of(Collection<String> values) {
        return new StatWipeConditions(Collections.unmodifiableList(new ArrayList<>(values)));
    }
}
