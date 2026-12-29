package gg.modl.backend.update.install;

import gg.modl.backend.infrastructure.disk.DiskSpaceFloor;
import gg.modl.update.state.UpdateFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.LongSupplier;

public final class InstallPreflight {
    private static final String PROBE = ".modl-write-probe";

    private final Path backupDirectory;
    private final LongSupplier estimatedBackupBytes;
    private final Runnable databaseProbe;

    public InstallPreflight(Path backupDirectory, LongSupplier estimatedBackupBytes, Runnable databaseProbe) {
        this.backupDirectory = backupDirectory;
        this.estimatedBackupBytes = estimatedBackupBytes;
        this.databaseProbe = databaseProbe;
    }

    void check(UpdateFiles files, long artifactBytes, boolean backsUp) throws InstallFailedException {
        requireWritable(files.root(), InstallProblem.PREPARATION);
        if (backsUp) {
            requireWritable(backupDirectory, InstallProblem.BACKUP_DIRECTORY);
        }
        try {
            databaseProbe.run();
        } catch (RuntimeException e) {
            throw new InstallFailedException(InstallProblem.DATABASE, "The database is not reachable", e);
        }
        long needed = artifactBytes + (backsUp ? estimatedBackupBytes.getAsLong() : 0);
        try {
            if (!DiskSpaceFloor.DEFAULT.admits(Files.getFileStore(files.root()), needed)) {
                throw new InstallFailedException(InstallProblem.DISK_SPACE, "Not enough free disk space in " + files.root()
                    + " for the update and its backup (" + needed + " bytes)");
            }
        } catch (IOException e) {
            throw new InstallFailedException(InstallProblem.DISK_SPACE, "The free disk space could not be read", e);
        }
    }

    private static void requireWritable(Path directory, InstallProblem problem) throws InstallFailedException {
        try {
            Files.createDirectories(directory);
            Path probe = directory.resolve(PROBE);
            Files.write(probe, new byte[] {1});
            Files.delete(probe);
        } catch (IOException e) {
            throw new InstallFailedException(problem, directory + " is not writable", e);
        }
    }
}
