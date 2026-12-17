package gg.modl.backend.replay.service;

import gg.modl.minecraft.replay.format.ReplayFileFormat;
import gg.modl.minecraft.replay.format.ReplayFileReader;
import gg.modl.minecraft.replay.format.ReplayFileScan;
import gg.modl.minecraft.replay.format.ReplayFormatException;
import gg.modl.minecraft.replay.format.ReplayLimits;
import gg.modl.minecraft.replay.format.ReplayVersionScan;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.stereotype.Component;

@Component
public class ReplayFileValidator {
    public ReplayFileCheck check(InputStream file) throws IOException {
        try (ReplayFileReader reader = ReplayFileReader.open(file, ReplayLimits.MAX_UNCOMPRESSED_BYTES)) {
            ReplayFileScan.scan(reader);
            return ReplayFileCheck.valid(ReplayFileFormat.FORMAT_VERSION);
        } catch (ReplayFormatException e) {
            return ReplayFileCheck.invalid(String.valueOf(e.getMessage()));
        }
    }

    public ReplayFileCheck checkAnyVersion(InputStream file) throws IOException {
        try {
            return ReplayFileCheck.valid(ReplayVersionScan.scan(file));
        } catch (ReplayFormatException e) {
            return ReplayFileCheck.invalid(String.valueOf(e.getMessage()));
        }
    }
}
