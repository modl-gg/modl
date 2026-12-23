package gg.modl.backend.homepage.data;

import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

final class HomepageLayoutFields {
    private HomepageLayoutFields() {
    }

    static String text(@Nullable String value) {
        return Objects.requireNonNullElse(value, "");
    }

    static List<FooterLink> footerLinks(@Nullable List<FooterLink> links) {
        return links == null ? List.of() : links.stream().filter(Objects::nonNull).toList();
    }
}
