package gg.modl.chat.text;

import gg.modl.chat.vectors.NormalizationVectors;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NormalizationVectorsTest {
    @Test
    void everyVectorMatches() throws IOException {
        List<NormalizationVectors.Vector> vectors = NormalizationVectors.read();

        assertTrue(vectors.size() > 40);
        assertEquals(Collections.emptyList(), NormalizationVectors.mismatches(vectors));
    }
}
