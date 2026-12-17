package gg.modl.minecraft.modded.adapter.mixin;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatTaskRuntimeNameTest {
    private static final String MAPPINGS_PROPERTY = "modl.namedToRuntimeMappings";

    @Test
    void theChatDecisionSelectsTheRuntimeNameForgeGivesTheChatTask() throws IOException {
        ChatTask task = ChatTask.filtering();
        String runtimeName = runtimeName(ChatTask.LISTENER, task.name(), task.descriptor());

        assertTrue(ChatTask.selectedNames().contains(runtimeName), runtimeName);
    }

    private static String runtimeName(String owner, String name, String descriptor) throws IOException {
        Path mappings = Path.of(Objects.requireNonNull(System.getProperty(MAPPINGS_PROPERTY), MAPPINGS_PROPERTY));
        List<String> lines = Files.readAllLines(mappings);
        boolean inOwner = false;
        String member = "\t" + name + " " + descriptor + " ";
        for (String line : lines) {
            if (!line.startsWith("\t")) {
                inOwner = line.startsWith(owner + " ");
            } else if (inOwner && line.startsWith(member)) {
                return line.substring(member.length()).trim();
            }
        }
        throw new AssertionError(owner + "." + name + descriptor + " has no runtime name in " + mappings);
    }
}
