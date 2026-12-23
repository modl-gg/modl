package gg.modl.backend.homepage.data;

import java.util.List;

public record HomepageLayout(boolean enabled, String tagline, String serverAddress, boolean showPlayerCount,
                             List<FooterLink> footerLinks, long cardsRevision) {
    public static final HomepageLayout DEFAULT = new HomepageLayout(true, "", "", false, List.of());

    public HomepageLayout {
        tagline = HomepageLayoutFields.text(tagline);
        serverAddress = HomepageLayoutFields.text(serverAddress);
        footerLinks = HomepageLayoutFields.footerLinks(footerLinks);
    }

    public HomepageLayout(boolean enabled, String tagline, String serverAddress, boolean showPlayerCount, List<FooterLink> footerLinks) {
        this(enabled, tagline, serverAddress, showPlayerCount, footerLinks, 0);
    }

    public HomepageLayout withCardsRevision(long revision) {
        return new HomepageLayout(enabled, tagline, serverAddress, showPlayerCount, footerLinks, revision);
    }
}
