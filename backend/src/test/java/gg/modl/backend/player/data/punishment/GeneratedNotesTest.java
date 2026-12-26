package gg.modl.backend.player.data.punishment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GeneratedNotesTest {
    @Test
    void theNotesModlWritesAreRecognized() {
        assertEquals("added evidence", GeneratedNotes.evidenceAdded());
        assertEquals("uploaded 3 evidence file(s)", GeneratedNotes.evidenceUploaded(3));
        assertEquals("opened appeal (#APPEAL-12)", GeneratedNotes.appealOpened("APPEAL-12"));
        assertTrue(GeneratedNotes.isGenerated(GeneratedNotes.evidenceAdded()));
        assertTrue(GeneratedNotes.isGenerated(GeneratedNotes.evidenceUploaded(3)));
        assertTrue(GeneratedNotes.isGenerated(GeneratedNotes.appealOpened("APPEAL-12")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "pardoned punishment",
        "Pardoned punishment ",
        "changed duration to permanent",
        "changed duration to 7 days",
        "issued permanent ban",
        "enabled alt blocking",
        "disabled alt blocking"
    })
    void notesOfEarlierVersionsAreRecognized(String note) {
        assertTrue(GeneratedNotes.isGenerated(note));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "uploaded cheats to the server",
        "uploaded evidence file(s)",
        "added evidence of xray",
        "pardoned punishment by mistake",
        "opened appeal and lied in it",
        "Cheating"
    })
    void aReasonWrittenByStaffIsNotAGeneratedNote(String note) {
        assertFalse(GeneratedNotes.isGenerated(note));
    }
}
