package gg.modl.update;

final class StateFormat {
    private StateFormat() {
    }

    static boolean isLater(JsonFields fields, int known) {
        try {
            return fields.integer("format") > known;
        } catch (InvalidJsonFieldException damaged) {
            return false;
        }
    }

    static void require(JsonFields fields, int expected) throws InvalidJsonFieldException {
        int format = fields.integer("format");
        if (format > expected) {
            throw new InvalidJsonFieldException("was written by a newer modl (format " + format + ")");
        }
        if (format != expected) {
            throw new InvalidJsonFieldException("has the unsupported format " + format);
        }
    }
}
