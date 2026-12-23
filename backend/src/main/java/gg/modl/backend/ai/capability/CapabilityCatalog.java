package gg.modl.backend.ai.capability;

import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public interface CapabilityCatalog<P extends CapabilityProvider> {
    List<P> all();

    Optional<P> find(@Nullable String id);

    boolean acceptsModel(P provider, String model);
}
