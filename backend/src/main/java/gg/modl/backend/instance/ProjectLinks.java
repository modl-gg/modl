package gg.modl.backend.instance;

public final class ProjectLinks {
    public static final String REPOSITORY = "https://github.com/modl-gg/modl";
    public static final String RELEASES = REPOSITORY + "/releases";
    public static final String RELEASES_API = "https://api.github.com/repos/modl-gg/modl/releases";
    public static final String PANEL_PORT_AND_TUNNELS = REPOSITORY + "/wiki/Panel-Port-and-Tunnels";

    private ProjectLinks() {
    }

    public static String releasePage(String version) {
        return RELEASES + "/tag/v" + version;
    }
}
