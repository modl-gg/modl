package gg.modl.minecraft.core.impl.http;

import gg.modl.minecraft.core.util.UrlEncoding;

import java.util.regex.Pattern;

public final class RequestPaths {
    private static final Pattern DOTS_ONLY = Pattern.compile("\\.+");

    private RequestPaths() {
    }

    public static String segment(Object value) {
        String encoded = UrlEncoding.encode(String.valueOf(value)).replace("+", "%20");
        return DOTS_ONLY.matcher(encoded).matches() ? encoded.replace(".", "%2E") : encoded;
    }

    public static String query(Object value) {
        return UrlEncoding.encode(String.valueOf(value));
    }
}
