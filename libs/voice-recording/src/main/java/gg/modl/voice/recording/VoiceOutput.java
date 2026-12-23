package gg.modl.voice.recording;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;

public interface VoiceOutput {
    Path directory();

    OutputStream create(Path file) throws IOException;
}
