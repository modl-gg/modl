package gg.modl.backend.update.rollout;

import gg.modl.backend.server.connection.KnownServer;
import java.util.List;
import java.util.Locale;

final class ServerNames {
    static final int NAMED = 10;
    private static final int MAX_NAME_LENGTH = 64;
    private static final String UNNAMED = "a server";

    private ServerNames() {
    }

    static String of(List<KnownServer> servers) {
        List<String> named = servers.stream().limit(NAMED).map(ServerNames::of).toList();
        int more = servers.size() - named.size();
        return String.join(", ", named) + (more > 0 ? ", and " + more + " more" : "");
    }

    private static String of(KnownServer server) {
        String name = !server.name().isBlank() ? server.name()
            : server.platform().isBlank() ? UNNAMED : "a " + server.platform().toLowerCase(Locale.ROOT) + " server";
        return name.length() > MAX_NAME_LENGTH ? name.substring(0, MAX_NAME_LENGTH) : name;
    }
}
