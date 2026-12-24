package gg.modl.minecraft.api.http.request;

import lombok.NonNull;
import lombok.Value;

import java.util.UUID;

@Value
public class DisruptiveMicrophone {
    @NonNull UUID player;
    @NonNull String serverName;
    long startedAtMs;
    long continuousMs;
    long bytesPerSecond;
}
