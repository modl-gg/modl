package gg.modl.minecraft.fabric.compat;

import com.mojang.authlib.properties.Property;

final class PropertyValues {
    private PropertyValues() {
    }

    static String of(Property property) {
        return property.getValue();
    }
}
