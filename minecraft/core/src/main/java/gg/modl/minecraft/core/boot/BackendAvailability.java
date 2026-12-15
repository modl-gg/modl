package gg.modl.minecraft.core.boot;

public interface BackendAvailability {
    BackendAvailability IGNORED = new BackendAvailability() {
        @Override
        public void restarting() {
        }

        @Override
        public void restarted() {
        }

        @Override
        public void restartFailed(StartupFailure failure) {
        }
    };

    void restarting();

    void restarted();

    void restartFailed(StartupFailure failure);
}
