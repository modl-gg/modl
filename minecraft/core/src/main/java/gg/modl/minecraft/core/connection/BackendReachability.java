package gg.modl.minecraft.core.connection;

import gg.modl.minecraft.api.http.PanelUnavailableException;

import java.util.concurrent.TimeoutException;

public interface BackendReachability {
    BackendReachability UNOBSERVED = new BackendReachability() {
        @Override
        public void answered() {
        }

        @Override
        public void unreachable() {
        }
    };

    void answered();

    void unreachable();

    static boolean isUnreachable(Throwable failure) {
        if (failure instanceof TimeoutException) return true;
        return failure instanceof PanelUnavailableException && ((PanelUnavailableException) failure).getCode() == null;
    }
}
