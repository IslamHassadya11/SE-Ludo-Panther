package model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the music choice a computer keeps for each player: the choice comes back from its line of text as it
 * was written, and a line that is not a whole choice gives no choice.
 */
class MusicChoiceTest {

    /**
     * A choice written as a line of text is read back the same: source, random order, repeat and the song.
     */
    @Test
    void aChoiceComesBackAsItWasKept() {
        MusicChoice choice = new MusicChoice("SOUNDTRACK", true, false, "Fireplace.mp3");
        assertEquals("SOUNDTRACK|true|false|Fireplace.mp3", choice.encode());
        assertEquals(choice, MusicChoice.decode(choice.encode()).orElseThrow());
        MusicChoice other = new MusicChoice("THEMES", false, true, "");
        assertEquals(other, MusicChoice.decode(other.encode()).orElseThrow());
    }

    /**
     * A player who never chose has no line, and a line with parts missing is not a choice: both give nothing, so
     * the music that plays stays.
     */
    @Test
    void aLineThatIsNotAWholeChoiceGivesNothing() {
        assertTrue(MusicChoice.decode(null).isEmpty());
        assertTrue(MusicChoice.decode("").isEmpty());
        assertTrue(MusicChoice.decode("SOUNDTRACK|true").isEmpty());
    }

    /**
     * A missing source or song is kept as an empty text, and only the word true switches random order or repeat on.
     */
    @Test
    void missingPartsAreEmptyAndOnlyTrueSwitchesOn() {
        MusicChoice empty = new MusicChoice(null, false, false, null);
        assertEquals("", empty.source());
        assertEquals("", empty.song());
        MusicChoice read = MusicChoice.decode("BOTH|yes|TRUE|a.mp3").orElseThrow();
        assertFalse(read.shuffle());
        assertFalse(read.repeat());
        assertEquals("BOTH", read.source());
        assertEquals("a.mp3", read.song());
    }
}
