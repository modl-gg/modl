package gg.modl.update;

import java.io.IOException;
import java.io.PrintStream;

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

    @FunctionalInterface
    interface Tool {
        String run(String[] args) throws ReleaseToolException, ReleaseVerificationException, IOException;
    }
}
