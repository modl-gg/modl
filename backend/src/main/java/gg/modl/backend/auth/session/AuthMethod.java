package gg.modl.backend.auth.session;

public enum AuthMethod {
    EMAIL_CODE(true),
    PASSWORD(true),
    PASSKEY(true),
    LOGIN_LINK(false),
    SETUP_CODE(true),
    INVITATION(true);

    private final boolean provesTheAccount;

    AuthMethod(boolean provesTheAccount) {
        this.provesTheAccount = provesTheAccount;
    }

    public boolean provesTheAccount() {
        return provesTheAccount;
    }

    public static AuthMethod fromStored(String stored) {
        return valueOf(stored);
    }
}
