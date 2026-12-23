package gg.modl.minecraft.api.http.response;

import lombok.Value;

@Value
public class WarningNotice {
    String issuer, reason;
}
