package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.connection.BackendEndpoint;

public interface BackendAvailability {
    BackendAvailability IGNORED = new BackendAvailability() {
        @Override
        public void restarting() {
        }

        @Override
        public void restarted(BackendEndpoint endpoint) {
        }

        @Override
        public void restartFailed(StartupFailure failure) {
        }
    };

    void restarting();

    void restarted(BackendEndpoint endpoint);

    void restartFailed(StartupFailure failure);
}
