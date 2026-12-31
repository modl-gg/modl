package gg.modl.backend.theme.data;

import gg.modl.backend.infrastructure.util.DigestUtils;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Objects;

public record CustomStylesheet(String css, boolean enabled) {
    public static final CustomStylesheet EMPTY = new CustomStylesheet("", true);
    private static final int REVISION_BYTES = 8;

    public CustomStylesheet {
        css = Objects.requireNonNullElse(css, "");
    }

    public CustomStylesheet withEnabled(boolean turnedOn) {
        return new CustomStylesheet(css, turnedOn);
    }

    public CustomStylesheet live() {
        return enabled ? this : EMPTY;
    }

    public boolean empty() {
        return css.isEmpty();
    }

    public byte[] bytes() {
        return css.getBytes(StandardCharsets.UTF_8);
    }

    public String revision() {
        if (empty()) {
            return "";
        }
        return HexFormat.of().formatHex(DigestUtils.sha256().digest(bytes()), 0, REVISION_BYTES);
    }
}
