package gg.modl.backend.update.install;

public interface UpdateInstaller {
    InstallState state();

    void install(InstallCommand command);
}
