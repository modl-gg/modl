package gg.modl.update.release;

import java.util.regex.Pattern;

final class Rc1ReaderFields {
    static final int LAUNCHER_API = 2;
    static final int EMBEDDED_HOST_API = 3;
    static final Pattern COMMIT = Pattern.compile("[0-9a-f]{40}");
    static final Pattern IMAGE_REPOSITORY = Pattern.compile("[a-z0-9][a-z0-9._/-]{0,199}");

    private Rc1ReaderFields() {
    }
}
