package gg.modl.backend.homepage.data;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record HomepageLayoutEdit(@Nullable Boolean enabled, String tagline, String serverAddress, boolean showPlayerCount,
                                 List<FooterLink> footerLinks) {
    public HomepageLayoutEdit {
        tagline = HomepageLayoutFields.text(tagline);
        serverAddress = HomepageLayoutFields.text(serverAddress);
        footerLinks = HomepageLayoutFields.footerLinks(footerLinks);
    }

    public HomepageLayout over(HomepageLayout stored, long cardsRevision) {
        boolean shown = enabled != null ? enabled : stored.enabled();
        return new HomepageLayout(shown, tagline, serverAddress, showPlayerCount, footerLinks, cardsRevision);
    }
}
