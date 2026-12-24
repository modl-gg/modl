package gg.modl.backend.livemoderation.ingest;

import java.util.List;

public interface KeptClips {
    void discard(List<String> clipIds);
}
