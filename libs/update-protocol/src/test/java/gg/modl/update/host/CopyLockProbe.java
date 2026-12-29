package gg.modl.update.host;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.TimeUnit;

public final class CopyLockProbe {
    public static final String HELD = "held";
    public static final String FREE = "free";

    private CopyLockProbe() {
    }

    public static void main(String[] args) throws IOException {
        try (FileChannel channel = FileChannel.open(Paths.get(args[0]), StandardOpenOption.WRITE)) {
            FileLock lock = channel.tryLock();
            System.out.println(lock == null ? HELD : FREE);
        }
    }

    public static String fromAnotherProcess(Path lockFile) throws IOException, InterruptedException, URISyntaxException {
        Path java = Paths.get(System.getProperty("java.home"), "bin", "java");
        Path classes = Paths.get(CopyLockProbe.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Process probe = new ProcessBuilder(java.toString(), "-cp", classes.toString(), CopyLockProbe.class.getName(),
            lockFile.toString()).redirectErrorStream(true).start();
        try (BufferedReader output = new BufferedReader(new InputStreamReader(probe.getInputStream(), StandardCharsets.UTF_8))) {
            String answer = output.readLine();
            if (!probe.waitFor(30, TimeUnit.SECONDS)) {
                throw new IOException("The lock probe did not end");
            }
            return answer;
        } finally {
            probe.destroyForcibly();
        }
    }
}
