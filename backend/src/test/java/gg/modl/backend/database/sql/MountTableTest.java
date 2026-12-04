package gg.modl.backend.database.sql;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class MountTableTest {
    private static final String ROOT = "25 1 8:1 / / rw,relatime shared:1 - ext4 /dev/sda1 rw";
    private static final String NOEXEC_DATA = "26 25 0:40 / /data rw,nosuid,nodev,noexec,relatime - tmpfs tmpfs rw,size=307200k,mode=1777";
    private static final String EXEC_DATA = "27 25 0:41 / /data rw,nosuid,nodev,relatime - tmpfs tmpfs rw,size=307200k";

    @Test
    void aFolderOnANoexecMountForbidsExecution() {
        MountTable mounts = MountTable.parse(List.of(ROOT, NOEXEC_DATA));

        assertTrue(mounts.forbidsExecution(Path.of("/data/tmp/sqlite/jvm-1-1796382888960")));
        assertTrue(mounts.forbidsExecution(Path.of("/data")));
    }

    @Test
    void aFolderOnAnExecMountAllowsExecution() {
        MountTable mounts = MountTable.parse(List.of(ROOT, NOEXEC_DATA));

        assertFalse(mounts.forbidsExecution(Path.of("/tmp/native/jvm-1-1796382888960")));
    }

    @Test
    void theDeepestMountHoldingTheFolderDecides() {
        MountTable mounts = MountTable.parse(List.of(ROOT, NOEXEC_DATA,
            "28 26 0:42 / /data/native rw,relatime - tmpfs tmpfs rw"));

        assertFalse(mounts.forbidsExecution(Path.of("/data/native/jvm-1-1796382888960")));
        assertTrue(mounts.forbidsExecution(Path.of("/data/tmp/sqlite")));
    }

    @Test
    void aMountPointMatchesWholePathComponentsOnly() {
        MountTable mounts = MountTable.parse(List.of(ROOT, NOEXEC_DATA));

        assertFalse(mounts.forbidsExecution(Path.of("/data2/tmp/sqlite")));
    }

    @Test
    void theLastMountStackedOnAPointDecides() {
        assertFalse(MountTable.parse(List.of(ROOT, NOEXEC_DATA, EXEC_DATA)).forbidsExecution(Path.of("/data/tmp")));
        assertTrue(MountTable.parse(List.of(ROOT, EXEC_DATA, NOEXEC_DATA)).forbidsExecution(Path.of("/data/tmp")));
    }

    @Test
    void escapedMountPointsAreDecoded() {
        MountTable mounts = MountTable.parse(List.of(ROOT,
            "29 25 0:43 / /srv/game\\040server/plugins rw,noexec - tmpfs tmpfs rw"));

        assertTrue(mounts.forbidsExecution(Path.of("/srv/game server/plugins/modl/data/tmp/sqlite")));
    }

    @Test
    void superBlockOptionsDoNotDecide() {
        MountTable mounts = MountTable.parse(List.of(ROOT,
            "30 25 0:44 / /data rw,relatime - tmpfs tmpfs rw,noexec"));

        assertFalse(mounts.forbidsExecution(Path.of("/data/tmp/sqlite")));
    }

    @Test
    void malformedLinesAndAMissingTableAllowExecution() {
        assertFalse(MountTable.parse(List.of("", "26 25 0:40", "26 25 0:40 / relative rw,noexec - tmpfs tmpfs rw"))
            .forbidsExecution(Path.of("/data/tmp/sqlite")));
        assertFalse(MountTable.parse(List.of()).forbidsExecution(Path.of("/data/tmp/sqlite")));
    }
}
