package gg.modl.minecraft.features.reporter.hook;

import gg.modl.minecraft.features.reporter.detection.DetectionSource;

import java.util.UUID;

public interface AnticheatFlagSink {
    void flag(DetectionSource source, UUID player, String playerName, String check, String details);

    void skipped(DetectionSource source, String check, String playerName);
}
