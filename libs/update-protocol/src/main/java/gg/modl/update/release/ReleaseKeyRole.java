package gg.modl.update.release;

import org.jspecify.annotations.Nullable;

public enum ReleaseKeyRole {
    SIGNING("signing", 1),
    RECOVERY("recovery", 2);

    private final String token;
    private final int maxKeys;

    ReleaseKeyRole(String token, int maxKeys) {
        this.token = token;
        this.maxKeys = maxKeys;
    }

    public String token() {
        return token;
    }

    int maxKeys() {
        return maxKeys;
    }

    boolean countsRevocations() {
        return this == RECOVERY;
    }

    static @Nullable ReleaseKeyRole named(String token) {
        for (ReleaseKeyRole role : values()) {
            if (role.token.equals(token)) {
                return role;
            }
        }
        return null;
    }

    static String names() {
        StringBuilder names = new StringBuilder();
        ReleaseKeyRole[] roles = values();
        for (int i = 0; i < roles.length; i++) {
            if (i > 0) {
                names.append(i < roles.length - 1 ? ", " : roles.length > 2 ? ", and " : " and ");
            }
            names.append(roles[i].token);
        }
        return names.toString();
    }
}
