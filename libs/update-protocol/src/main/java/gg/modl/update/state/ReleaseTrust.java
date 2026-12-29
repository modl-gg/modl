package gg.modl.update.state;

import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.release.ReleaseVerificationException;
import gg.modl.update.release.SignedRelease;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Set;

public final class ReleaseTrust {
    private final ReleaseKeys bundled;
    private final UpdateFiles files;
    private final List<UpdateFiles> alsoRevokedIn;

    private ReleaseTrust(ReleaseKeys bundled, UpdateFiles files, List<UpdateFiles> alsoRevokedIn) {
        this.bundled = bundled;
        this.files = files;
        this.alsoRevokedIn = alsoRevokedIn;
    }

    public static ReleaseTrust of(ReleaseKeys bundled, UpdateFiles files) {
        return new ReleaseTrust(bundled, files, Collections.<UpdateFiles>emptyList());
    }

    public ReleaseTrust alsoRevokedIn(UpdateFiles others) {
        return new ReleaseTrust(bundled, files, Collections.singletonList(others));
    }

    public ReleaseKeys keys() throws UpdateStateException {
        ReleaseKeys trusted = bundled.without(files.readRevokedKeys());
        for (UpdateFiles others : alsoRevokedIn) {
            trusted = trusted.without(others.readRevokedKeys());
        }
        return trusted;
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
