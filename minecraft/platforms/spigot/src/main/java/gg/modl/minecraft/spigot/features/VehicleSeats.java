package gg.modl.minecraft.spigot.features;

import gg.modl.minecraft.core.util.PublicMethods;
import org.bukkit.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

final class VehicleSeats {
    private final @Nullable Method passengers;

    private VehicleSeats(@Nullable Method passengers) {
        this.passengers = passengers;
    }

    static VehicleSeats ofServer() {
        return of(Entity.class);
    }

    static VehicleSeats of(Class<? extends Entity> entityType) {
        return new VehicleSeats(PublicMethods.instanceWithParameters(entityType, "getPassengers").orElse(null));
    }

    int[] inSeatOrder(Entity vehicle, List<Integer> riders) {
        List<Integer> seated = riders.size() > 1 ? seatedOn(vehicle) : Collections.emptyList();
        return riders.stream()
                .sorted(Comparator.comparingInt(rider -> seatOf(rider, seated)))
                .mapToInt(Integer::intValue)
                .toArray();
    }

    private static int seatOf(Integer rider, List<Integer> seated) {
        int seat = seated.indexOf(rider);
        return seat < 0 ? seated.size() : seat;
    }

    private List<Integer> seatedOn(Entity vehicle) {
        Method accessor = passengers;
        if (accessor == null) return new ArrayList<>();
        try {
            List<Integer> seated = new ArrayList<>();
            Object listed = accessor.invoke(vehicle);
            if (!(listed instanceof List)) return seated;
            for (Object passenger : (List<?>) listed) {
                if (passenger instanceof Entity) seated.add(((Entity) passenger).getEntityId());
            }
            return seated;
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            return new ArrayList<>();
        }
    }
}
