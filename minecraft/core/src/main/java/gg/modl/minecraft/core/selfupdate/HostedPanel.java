package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;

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
