package gg.modl.minecraft.api;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;

@Getter @NoArgsConstructor @AllArgsConstructor
public class IPAddress {
    private @Nullable String ipAddress;
    private @Nullable String country;
    private @Nullable String region;
    private @Nullable String asn;
    private @Nullable Instant firstLogin;
    private List<Instant> logins;
    private boolean proxy;
    private boolean hosting;
}
