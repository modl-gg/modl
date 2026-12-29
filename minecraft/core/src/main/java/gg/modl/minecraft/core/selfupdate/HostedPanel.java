package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.release.SignedRelease;
import gg.modl.update.version.ReleaseVersion;

import java.util.function.BooleanSupplier;

public interface HostedPanel {
    HostedPanel NONE = new HostedPanel() {
        @Override
        public void requireUpdatable(SignedRelease release) {
        }

        @Override
        public void prepare(ReleaseVersion version, BooleanSupplier stopping) {
        }
    };

    void requireUpdatable(SignedRelease release) throws SelfUpdateException;

    void prepare(ReleaseVersion version, BooleanSupplier stopping) throws SelfUpdateException;
}
