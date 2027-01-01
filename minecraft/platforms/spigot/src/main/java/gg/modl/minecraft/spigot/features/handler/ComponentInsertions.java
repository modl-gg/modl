package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.util.PublicMethods;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.TranslatableComponent;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

final class ComponentInsertions {
    private static final Method ARGUMENTS = Stream.of("arguments", "args")
            .flatMap(name -> PublicMethods.withoutParameters(TranslatableComponent.class, name).stream())
            .findFirst().orElseThrow(NoSuchMethodError::new);

    private ComponentInsertions() {
    }

    static Set<String> of(@Nullable Object message) throws ReflectiveOperationException {
        Set<String> insertions = new HashSet<>();
        if (message instanceof Component) collect((Component) message, insertions);
        return insertions;
    }

    private static void collect(Component component, Set<String> insertions) throws ReflectiveOperationException {
        String insertion = component.insertion();
        if (insertion != null) insertions.add(insertion);
        if (component instanceof TranslatableComponent) {
            for (Object argument : (List<?>) ARGUMENTS.invoke(component)) {
                if (argument instanceof ComponentLike) collect(((ComponentLike) argument).asComponent(), insertions);
            }
        }
        for (Component child : component.children()) collect(child, insertions);
    }
}
