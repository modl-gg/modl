package gg.modl.update;

import java.io.IOException;
import java.util.Set;

public final class ReleaseTrust {
    private final ReleaseKeys bundled;
    private final UpdateFiles files;

    private ReleaseTrust(ReleaseKeys bundled, UpdateFiles files) {
        this.bundled = bundled;
        this.files = files;
    }

    public static ReleaseTrust of(ReleaseKeys bundled, UpdateFiles files) {
        return new ReleaseTrust(bundled, files);
    }

    public ReleaseKeys keys() throws UpdateStateException {
        return bundled.without(files.readRevokedKeys());
    }

    public SignedRelease verify(byte[] envelope) throws ReleaseVerificationException, IOException {
        SignedRelease release = SignedRelease.verify(envelope, keys());
        files.recordRevokedKeys(release.honoredRevocations());
        return release;
    }

    public SignedRelease verifyInstalled(byte[] envelope) throws ReleaseVerificationException {
        return SignedRelease.verify(envelope, bundled);
    }

    public Set<String> installedKeyIds() {
        return bundled.keyIds();
    }

    public boolean offersUpdates() throws UpdateStateException {
        return !keys().isEmpty();
    }
}
