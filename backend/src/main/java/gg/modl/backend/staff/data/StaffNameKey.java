package gg.modl.backend.staff.data;

import org.jspecify.annotations.Nullable;

public final class StaffNameKey {
    private static final int ASCII_CASE_OFFSET = 'a' - 'A';

    private StaffNameKey() {
    }

    public static String of(String name) {
        char[] characters = name.toCharArray();
        for (int index = 0; index < characters.length; index++) {
            if (characters[index] >= 'A' && characters[index] <= 'Z') {
                characters[index] = (char) (characters[index] + ASCII_CASE_OFFSET);
            }
        }
        return new String(characters);
    }

    public static @Nullable String ofNullable(@Nullable String name) {
        return name == null ? null : of(name);
    }
}
