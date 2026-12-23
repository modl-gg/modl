package gg.modl.minecraft.core.network.link;

import java.util.regex.Pattern;

final class ServerNames {
    static final Pattern KEY_NAME = Pattern.compile("[A-Za-z0-9_.-]{1,64}");

    private ServerNames() {
    }

    static boolean isKeyName(String name) {
        return KEY_NAME.matcher(name).matches();
    }
}
