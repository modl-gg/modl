package gg.modl.minecraft.core.config;

import java.util.ArrayList;
import java.util.List;

public final class RejectedConfigFiles extends RuntimeException {
    private static final long serialVersionUID = 1L;

    RejectedConfigFiles(List<UnreadableConfigFile> files) {
        super(describe(files), null, false, false);
    }

    private static String describe(List<UnreadableConfigFile> files) {
        List<String> descriptions = new ArrayList<>();
        for (UnreadableConfigFile file : files) descriptions.add(file.getMessage());
        return String.join("; ", descriptions);
    }
}
