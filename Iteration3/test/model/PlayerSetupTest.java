package model;

import java.util.List;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of the class {@link Player}: the checks of the game setup before Start, the players' names and their
 * colors (FR-09–12). Test IDs UT-P-01 to UT-P-12 of the tests document (iteration3_tests_Panther).
 */
class PlayerSetupTest {

    private static final Player.Color GREEN = Player.Color.PRESETS.get(0);
    private static final Player.Color YELLOW = Player.Color.PRESETS.get(1);
    private static final Player.Color BLUE = Player.Color.PRESETS.get(2);
    private static final Player.Color RED = Player.Color.PRESETS.get(3);

    private static Player.Setup p(String name, Player.Color color) {
        return new Player.Setup(name, color);
    }

    private static List<Player.SetupProblem.Kind> kinds(List<Player.Setup> setups) {
        return Player.setupProblems(setups).stream().map(Player.SetupProblem::kind).toList();
    }

    /**
     * UT-P-01: two players with good names and different colors may start (FR-09, FR-12).
     */
    @Test
    void twoGoodPlayersMayStart() {
        assertTrue(kinds(List.of(p("Dana", GREEN), p("Omar", BLUE))).isEmpty());
    }

    /**
     * UT-P-02: four players may start (FR-09).
     */
    @Test
    void fourPlayersMayStart() {
        assertTrue(kinds(List.of(p("Ann", GREEN), p("Ben", YELLOW), p("Cal", BLUE), p("Dan", RED))).isEmpty());
    }

    /**
     * UT-P-03: one player alone may not start (FR-09).
     */
    @Test
    void onePlayerMayNotStart() {
        assertEquals(List.of(Player.SetupProblem.Kind.PLAYER_COUNT), kinds(List.of(p("Dana", GREEN))));
    }

    /**
     * UT-P-04: five players may not start (FR-09).
     */
    @Test
    void fivePlayersMayNotStart() {
        Player.Color purple = Player.Color.PRESETS.get(4);
        assertTrue(kinds(List.of(p("A", GREEN), p("B", YELLOW), p("C", BLUE), p("D", RED), p("E", purple)))
                .contains(Player.SetupProblem.Kind.PLAYER_COUNT));
    }

    /**
     * UT-P-05: an empty name, or one of spaces only, is refused (FR-10).
     */
    @Test
    void emptyNameIsRefused() {
        assertFalse(Player.isValidName(""));
        assertFalse(Player.isValidName("   "));
        assertEquals(List.of(Player.SetupProblem.Kind.NAME_EMPTY), kinds(List.of(p(" ", GREEN), p("Omar", BLUE))));
    }

    /**
     * UT-P-06: a name of 1 and of 10 characters is accepted; 11 characters is refused (FR-10).
     */
    @Test
    void nameLengthLimits() {
        assertTrue(Player.isValidName("A"));
        assertTrue(Player.isValidName("Abcdefghij"));
        assertFalse(Player.isValidName("Abcdefghijk"));
    }

    /**
     * UT-P-07: a name with symbols is refused; letters, digits and spaces are fine (FR-10).
     */
    @Test
    void namesWithSymbolsAreRefused() {
        assertFalse(Player.isValidName("Dana!"));
        assertTrue(Player.isValidName("Dana 2"));
    }

    /**
     * UT-P-08: Hebrew and Arabic letters count as letters (FR-10).
     */
    @Test
    void hebrewAndArabicNamesAreAccepted() {
        assertTrue(Player.isValidName("דנה"));
        assertTrue(Player.isValidName("عمر"));
    }

    /**
     * UT-P-09: two names that differ only in upper and lower case are the same name (FR-10).
     */
    @Test
    void sameNameIgnoringCaseIsRefused() {
        assertEquals(List.of(Player.SetupProblem.Kind.SAME_NAME), kinds(List.of(p("Dana", GREEN), p("DANA", BLUE))));
    }

    /**
     * UT-P-10: two players may not choose the same color (FR-11).
     */
    @Test
    void sameColorIsRefused() {
        assertEquals(List.of(Player.SetupProblem.Kind.SAME_COLOR), kinds(List.of(p("Dana", GREEN), p("Omar", GREEN))));
    }

    /**
     * UT-P-11: two colors that look almost the same are refused (FR-11).
     */
    @Test
    void colorsThatLookAlikeAreRefused() {
        Player.Color almostGreen = Player.Color.of(GREEN.rgb() + 0x000A00);
        assertEquals(List.of(Player.SetupProblem.Kind.SIMILAR_COLORS),
                kinds(List.of(p("Dana", GREEN), p("Omar", almostGreen))));
    }

    /**
     * UT-P-12: a player without a color may not start (FR-12).
     */
    @Test
    void playerWithoutColorIsRefused() {
        assertEquals(List.of(Player.SetupProblem.Kind.NO_COLOR), kinds(List.of(p("Dana", GREEN), p("Omar", null))));
    }
}
