package gg.modl.minecraft.core.selfupdate;

import lombok.Value;

import java.nio.file.Path;

@Value
class JarFileToPlace {
    Path file;
    String sha256;
}
