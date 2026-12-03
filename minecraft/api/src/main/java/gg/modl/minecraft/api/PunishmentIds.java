package gg.modl.minecraft.api;

import org.jspecify.annotations.Nullable;

import java.util.regex.Pattern;

public final class PunishmentIds {
    public static final int MAX_LENGTH = 64;

    private static final Pattern SHORT_FORM = Pattern.compile("^[A-Z0-9]{8}$");

    private PunishmentIds() {}

    public static boolean isWellFormed(@Nullable String id) {
        if (id == null || id.trim().isEmpty() || id.codePointCount(0, id.length()) > MAX_LENGTH) return false;
        for (int index = 0; index < id.length(); index++) {
            if (Character.isISOControl(id.charAt(index))) return false;
        }
        return true;
    }

    public static boolean isShortForm(String target) {
        return SHORT_FORM.matcher(target).matches();
    }
}
