package gov.nih.nci.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

public class CharMapperTest {

    private final CharMapper mapper = new CharMapper();

    @Test
    public void loadsEveryEntryInTheSymbolMap() throws Exception {
        int entries = 0;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream("/symbolmap.data"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty() && !line.startsWith("#")) {
                    entries++;
                }
            }
        }
        assertEquals(entries, mapper.size());
    }

    @Test
    public void mapsTypographicPunctuationToAscii() {
        assertEquals("\"quoted\" 'single' a-b +/-", mapper.fix("\u201Cquoted\u201D \u2018single\u2019 a\u2013b \u00B1"));
        assertEquals("<= >=", mapper.fix("\u2264 \u2265"));
    }

    // These entries map to '|' / '||' and were silently mapped to "" (deleted) by the old pipe-splitting parser.
    @Test
    public void mapsEntriesWhoseTargetIsAPipe() {
        assertEquals("|", mapper.mappingFor(0x01C0));
        assertEquals("|", mapper.mappingFor(0x05C0));
        assertEquals("||", mapper.mappingFor(0x2016));
        assertEquals("|", mapper.mappingFor(0x2223));
        assertEquals("|", mapper.mappingFor(0x2758));
        assertEquals("a|b", mapper.fix("a\u2223b"));
    }

    @Test
    public void noBreakAndZeroWidthSpacesBecomeSingleSpaces() {
        assertEquals("a b c", mapper.fix("a\u00A0\u00A0b\u200Bc"));
    }

    @Test
    public void trimsAndCollapsesSpaces() {
        assertEquals("one two three", mapper.fix("  one   two  three  "));
    }

    @Test
    public void definitionsKeepSentenceSpacing() {
        assertEquals("First.  Second", mapper.fix("First.  Second", true));
        assertEquals("First. Second", mapper.fix("First.  Second"));
    }

    @Test
    public void leavesUnmappedCharactersIncludingSupplementaryOnes() {
        String smiley = new String(Character.toChars(0x1F600));
        assertEquals("caf\u00E9 " + smiley, mapper.fix("caf\u00E9 " + smiley));
        assertNull(mapper.mappingFor('a'));
    }

    @Test
    public void nullIsPassedThrough() {
        assertNull(mapper.fix(null));
        assertNotNull(mapper.fix(""));
    }
}
