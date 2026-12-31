package gg.modl.minecraft.spigot.features;

import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import gg.modl.minecraft.core.util.PublicMethods;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Optional;

@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class ServerSwings {
    private static final String NO_ANIMATION = "NONE";
    private static final ClassValue<Optional<ServerSwings>> OF_PLAYERS = new ClassValue<Optional<ServerSwings>>() {
        @Override
        protected Optional<ServerSwings> computeValue(Class<?> type) {
            return PublicMethods.withoutParameters(type, "getHandle").stream()
                    .map(ServerSwings::through)
                    .filter(Optional::isPresent)
                    .map(Optional::get)
                    .findFirst();
        }
    };

    private final Method handle;
    private final Method currentSwing;
    private final Method hand;
    private final Method animation;
    private final Method animationType;

    static Optional<ServerSwings> of(Player player) {
        return OF_PLAYERS.get(player.getClass());
    }

    private static Optional<ServerSwings> through(Method handle) {
        return getter(handle.getReturnType(), "getCurrentSwing")
                .flatMap(swing -> getter(swing.getReturnType(), "hand")
                        .flatMap(hand -> getter(swing.getReturnType(), "animation")
                                .flatMap(animation -> getter(animation.getReturnType(), "type")
                                        .map(type -> new ServerSwings(handle, swing, hand, animation, type)))));
    }

    private static Optional<Method> getter(Class<?> type, String name) {
        return PublicMethods.withoutParameters(type, name).stream().findFirst();
    }

    @Nullable Object current(Player player) throws ReflectiveOperationException {
        return currentSwing.invoke(handle.invoke(player));
    }

    @Nullable InteractionHand visibleHand(Object swing) throws ReflectiveOperationException {
        if (NO_ANIMATION.equals(nameOf(animationType.invoke(animation.invoke(swing))))) return null;
        return InteractionHand.valueOf(nameOf(hand.invoke(swing)));
    }

    private static String nameOf(Object constant) {
        return ((Enum<?>) constant).name();
    }
}
