package gg.modl.backend.homepage.data;

import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record HomepageLayoutEdit(@Nullable Boolean enabled, String tagline, String serverAddress, boolean showPlayerCount,
                                 List<FooterLink> footerLinks) {
    public HomepageLayoutEdit {
        tagline = Objects.requireNonNullElse(tagline, "");
        serverAddress = Objects.requireNonNullElse(serverAddress, "");
        footerLinks = footerLinks == null ? List.of() : footerLinks.stream().filter(Objects::nonNull).toList();
    }

    public HomepageLayout over(HomepageLayout stored, long cardsRevision) {
        boolean shown = enabled != null ? enabled : stored.enabled();
        return new HomepageLayout(shown, tagline, serverAddress, showPlayerCount, footerLinks, cardsRevision);
    }
}
