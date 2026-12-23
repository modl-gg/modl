package gg.modl.backend.media.hold;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import java.util.List;
import java.util.Set;

public interface MediaHold {

    Set<String> held(Server server, MediaKind kind, List<String> mediaIds);
}
