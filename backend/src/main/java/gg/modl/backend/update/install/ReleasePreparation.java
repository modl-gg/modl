package gg.modl.backend.update.install;

import gg.modl.update.SignedRelease;
import java.io.IOException;

@FunctionalInterface
public interface ReleasePreparation {
    ReleasePreparation NONE = release -> {
    };

    void prepare(SignedRelease release) throws IOException;
}
