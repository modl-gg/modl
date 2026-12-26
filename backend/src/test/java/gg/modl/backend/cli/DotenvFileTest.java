package gg.modl.backend.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DotenvFileTest {
    @TempDir
    Path directory;

    @Test
    void withoutTheFileNothingIsSet() {
        assertThat(DotenvFile.from(directory)).isEmpty();
    }

    @Test
    void blankModlVariablesCountAsUnset() throws Exception {
        Files.writeString(directory.resolve(".env"), """
            MODL_DATABASE_URL=
            MODL_DATA_DIR="  "
            OTHER=
            MODL_PORT=9090
            """);

        assertThat(DotenvFile.from(directory)).containsExactly(entry("OTHER", ""), entry("MODL_PORT", "9090"));
    }

    @Test
    void aBrokenSecretIsNotInTheMessage() throws Exception {
        Files.writeString(directory.resolve(".env"), "MODL_PORT=9090\nMODL_API_KEY=\"hunter2\n");

        assertThatThrownBy(() -> DotenvFile.from(directory)).isInstanceOf(InvalidDotenvException.class)
            .hasMessageContaining("line 2").hasMessageContaining("MODL_API_KEY").hasMessageNotContaining("hunter2").hasNoCause();
    }

    @Test
    void aFileThatCannotBeReadIsRefused() throws Exception {
        Files.createDirectory(directory.resolve(".env"));

        assertThatThrownBy(() -> DotenvFile.from(directory)).isInstanceOf(InvalidDotenvException.class)
            .hasMessageStartingWith("./.env could not be read: ");
    }
}
