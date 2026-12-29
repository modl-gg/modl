package gg.modl.minecraft.core.embedded.payload;

import lombok.Value;

@Value
class CentralLibrary {
    MavenArtifact artifact;
    ServerLibrary file;
}
