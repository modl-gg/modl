package gg.modl.backend.maintenance;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;

public final class TestMaintenance {
    private TestMaintenance() {
    }

    public static MaintenanceOperations none() {
        return over(List::of);
    }

    public static MaintenanceOperations with(MaintenanceActivity... activities) {
        List<MaintenanceActivity> fixed = List.of(activities);
        return over(() -> fixed);
    }

    @SuppressWarnings("unchecked")
    public static MaintenanceOperations over(Supplier<List<MaintenanceActivity>> activities) {
        ObjectProvider<MaintenanceActivity> provider = mock(ObjectProvider.class);
        when(provider.stream()).thenAnswer(invocation -> List.copyOf(activities.get()).stream());
        return new MaintenanceOperations(provider);
    }

    public static MaintenanceActivity activity(MaintenanceKind kind, BooleanSupplier active) {
        return new MaintenanceActivity() {
            @Override
            public MaintenanceKind kind() {
                return kind;
            }

            @Override
            public boolean isActive() {
                return active.getAsBoolean();
            }
        };
    }
}
