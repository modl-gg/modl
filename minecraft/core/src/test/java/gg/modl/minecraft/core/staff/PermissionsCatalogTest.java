package gg.modl.minecraft.core.staff;

import gg.modl.proto.fixtures.PermissionIds;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionsCatalogTest {
    @Test
    void everyPluginPermissionIsInTheBackendCatalog() throws IllegalAccessException {
        List<String> catalog = PermissionIds.catalog();
        List<String> unknown = new ArrayList<>();
        for (String permission : checkedPermissions()) {
            if (!catalog.contains(permission)) unknown.add(permission);
        }

        assertTrue(catalog.size() > 0);
        assertEquals(new ArrayList<String>(), unknown);
    }

    private static List<String> checkedPermissions() throws IllegalAccessException {
        List<String> permissions = new ArrayList<>();
        for (Field field : Permissions.class.getFields()) {
            if (!Modifier.isStatic(field.getModifiers()) || field.getType() != String.class) continue;
            String value = (String) field.get(null);
            if (value.equals(Permissions.ADMIN) || value.startsWith(Permissions.PUNISHMENT_APPLY_PREFIX)) continue;
            permissions.add(value);
        }
        return permissions;
    }
}
