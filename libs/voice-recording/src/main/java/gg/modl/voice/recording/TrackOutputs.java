package gg.modl.voice.recording;

import java.io.IOException;
import java.io.OutputStream;

interface TrackOutputs {
    OutputStream open(int channels) throws IOException;
}
