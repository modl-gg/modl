package gg.modl.backend.auth.signin;

public enum EmailChangeProof {
    AUTHENTICATOR,
    PASSWORD,
    CURRENT_ADDRESS_CODE;

    public static EmailChangeProof forFactors(boolean totpEnabled, boolean hasPassword) {
        if (totpEnabled) {
            return AUTHENTICATOR;
        }
        return hasPassword ? PASSWORD : CURRENT_ADDRESS_CODE;
    }
}
