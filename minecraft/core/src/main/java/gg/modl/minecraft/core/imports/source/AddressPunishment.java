package gg.modl.minecraft.core.imports.source;

import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
public class AddressPunishment {
    @Nullable String address;
    SourcePunishment punishment;
}
