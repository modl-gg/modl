package gg.modl.backend.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class DotenvParserTest {

    @Test
    void assignmentsAreReadAndCommentsAndEmptyLinesAreSkipped() {
        assertThat(DotenvParser.parse("""
            # the panel
            MODL_PORT=9090

              # indented comment
            export MODL_BIND_ADDRESS = 127.0.0.1
            EMPTY=
            """)).containsExactly(entry("MODL_PORT", "9090"), entry("MODL_BIND_ADDRESS", "127.0.0.1"), entry("EMPTY", ""));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "pa$$word$1 | pa$$word$1",
        "pa#ss | pa#ss",
        "value # comment | value",
        "# only a comment | ``",
        "'pa$s #1 \\n' | pa$s #1 \\n",
        "\"a \\\"b\\\" \\\\ \\$c # d\" # comment | a \"b\" \\ $c # d",
        "\"C:\\modl\" | C:\\modl",
        "a=b=c | a=b=c",
        "it's | it's",
        "' secret ' | ` secret `"
    })
    void valuesFollowTheirQuoting(String written, String expected) {
        assertThat(DotenvParser.parse("NAME=" + written)).containsExactly(entry("NAME", expected));
    }

    @Test
    void doubleQuotedLineBreaksAreRead() {
        assertThat(DotenvParser.parse("NAME=\"a\\nb\\tc\"")).containsExactly(entry("NAME", "a\nb\tc"));
    }

    @Test
    void windowsLineEndsAndAByteOrderMarkAreNotPartOfTheEntries() {
        assertThat(DotenvParser.parse("\uFEFFFIRST=1\r\nSECOND=2\r\n")).containsExactly(entry("FIRST", "1"), entry("SECOND", "2"));
    }

    @Test
    void theLastAssignmentOfANameWins() {
        assertThat(DotenvParser.parse("NAME=1\nNAME=2")).containsExactly(entry("NAME", "2"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"hunter2", "my name=hunter2", "=hunter2", "1NAME=hunter2"})
    void aLineWithoutANameIsRefusedByItsNumberOnly(String line) {
        assertThatThrownBy(() -> DotenvParser.parse("FIRST=1\n" + line)).isInstanceOf(InvalidDotenvException.class)
            .hasMessage("./.env line 2 is not NAME=value").hasNoCause();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"hunter2", "'hunter2", "'hunter2'x", "'hunt'er2'", "\"hunter2\\\"", "'hunter2'#x"})
    void aBrokenQuoteNamesTheVariableAndNeverItsValue(String value) {
        assertThatThrownBy(() -> DotenvParser.parse("MODL_API_KEY=" + value)).isInstanceOf(InvalidDotenvException.class)
            .hasMessage("./.env line 1 is not NAME=value: check the quotes of MODL_API_KEY").hasNoCause();
    }
}
