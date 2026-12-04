package dev.simplix.cirrus.menu;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.experimental.UtilityClass;

@UtilityClass
public class Menus {

    private final Map<UUID, DisplayedMenu> menuMap = new ConcurrentHashMap<>();

    public Optional<DisplayedMenu> of(UUID uuid) {
        return Optional.ofNullable(menuMap.get(uuid));
    }

    public DisplayedMenu register(UUID uuid, DisplayedMenu menu) {
        return menuMap.put(uuid, menu);
    }

    public DisplayedMenu remove(UUID uuid) {
        final DisplayedMenu remove = menuMap.remove(uuid);
        if (remove != null) {
            remove.value().handleClose();
        }
        return remove;
    }

    public boolean remove(UUID uuid, DisplayedMenu menu) {
        boolean removed = menuMap.remove(uuid, menu);
        if (removed) {
            menu.value().handleClose();
        }
        return removed;
    }

    public Collection<DisplayedMenu> all() {
        return Collections.unmodifiableCollection(menuMap.values());
    }
}
