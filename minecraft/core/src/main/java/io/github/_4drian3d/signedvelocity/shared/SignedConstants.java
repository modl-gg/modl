package io.github._4drian3d.signedvelocity.shared;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.CRC32;

public final class SignedConstants {
  public static final String SIGNED_NAMESPACE = "signedvelocity";
  public static final String SIGNED_CHANNEL = "main";
  public static final String SIGNED_PLUGIN_CHANNEL = SIGNED_NAMESPACE + ':' + SIGNED_CHANNEL;
  public static final int MAX_DENIED_TEXT_LENGTH = 256;
  public static final int VERDICT_KEY_LENGTH = 8;

  private SignedConstants() {
  }

  public static String deniedTextExcerpt(final String text) {
    return text.length() > MAX_DENIED_TEXT_LENGTH ? text.substring(0, MAX_DENIED_TEXT_LENGTH) : text;
  }

  public static String verdictKey(final String text) {
    final String withoutSlash = text.startsWith("/") ? text.substring(1) : text;
    final CRC32 checksum = new CRC32();
    checksum.update(normalizedSpace(withoutSlash).getBytes(StandardCharsets.UTF_8));
    return String.format(Locale.ROOT, "%08x", checksum.getValue());
  }

  public static boolean isVerdictKey(final String value) {
    if (value.length() != VERDICT_KEY_LENGTH) {
      return false;
    }
    for (int i = 0; i < value.length(); i++) {
      final char c = value.charAt(i);
      if ((c < '0' || c > '9') && (c < 'a' || c > 'f')) {
        return false;
      }
    }
    return true;
  }

  private static String normalizedSpace(final String text) {
    final StringBuilder normalized = new StringBuilder(text.length());
    boolean pendingSpace = false;
    for (int i = 0; i < text.length(); i++) {
      final char c = text.charAt(i);
      if (Character.isWhitespace(c)) {
        pendingSpace = normalized.length() > 0;
        continue;
      }
      if (pendingSpace) {
        normalized.append(' ');
        pendingSpace = false;
      }
      normalized.append(c);
    }
    return normalized.toString();
  }
}
