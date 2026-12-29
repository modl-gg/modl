package gg.modl.update.release;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

final class ReleaseTools {
    private ReleaseTools() {
    }

    static int run(Tool tool, String[] args, PrintStream out, PrintStream err) {
        try {
            out.println(tool.run(args));
            return 0;
        } catch (ReleaseToolException | ReleaseVerificationException | IOException | IllegalArgumentException | IllegalStateException e) {
            err.println(e.getMessage());
            return 1;
        }
    }

    static ReleaseKeys releaseKeys(Path file) throws IOException, ReleaseToolException {
        ReleaseKeys keys = parseReleaseKeys(file);
        if (keys.isEmpty()) {
            throw new ReleaseToolException(file + " lists no release keys");
        }
        return keys;
    }

    static ReleaseKeys parseReleaseKeys(Path file) throws IOException, ReleaseToolException {
        try {
            return ReleaseKeys.parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        } catch (IllegalStateException e) {
            throw new ReleaseToolException(file + ": " + e.getMessage());
        }
    }

    @FunctionalInterface
    interface Tool {
        String run(String[] args) throws ReleaseToolException, ReleaseVerificationException, IOException;
    }
}
