package model;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of the class {@link Board}: the board of each level, its size and its special squares (FR-14–17 and
 * table 1 of the SRS). Each test checks one thing about one board. Test IDs UT-B-01 to UT-B-15 of the tests
 * document (iteration3_tests_Panther).
 */
class BoardLevelsTest {

    private Board easy;
    private Board medium;
    private Board hard;

    /**
     * Fixture: the board of each level, built with the same fixed seed, so the random squares are the same in
     * every run.
     */
    @BeforeEach
    void setUp() {
        easy = Board.build(Game.Level.EASY, new SplittableRandom(7));
        medium = Board.build(Game.Level.MEDIUM, new SplittableRandom(7));
        hard = Board.build(Game.Level.HARD, new SplittableRandom(7));
    }

    /**
     * @return how many question squares of this level the board has
     */
    private static long questionSquaresOfLevel(Board board, Game.Level level) {
        return board.sharedTrack().stream()
                .filter(square -> square instanceof QuestionSquare question && question.questionLevel() == level)
                .count();
    }

    /**
     * UT-B-01: the Easy board has one track of 52 squares (FR-14, table 1).
     */
    @Test
    void easyTrackHas52Squares() {
        assertEquals(52, easy.sharedTrack().size());
    }

    /**
     * UT-B-02: the Medium board has two tracks, 116 squares together (FR-14, table 1).
     */
    @Test
    void mediumTracksHave116Squares() {
        assertEquals(116, medium.sharedTrack().size());
    }

    /**
     * UT-B-03: the Hard board has three tracks, 188 squares together (FR-14, table 1).
     */
    @Test
    void hardTracksHave188Squares() {
        assertEquals(188, hard.sharedTrack().size());
    }

    /**
     * UT-B-04: the Easy board is a grid of 15 rows (FR-14).
     */
    @Test
    void easyGridHas15Rows() {
        assertEquals(15, easy.rows());
    }

    /**
     * UT-B-05: the Hard board is a grid of 19 columns, two more for each extra track (FR-14).
     */
    @Test
    void hardGridHas19Columns() {
        assertEquals(19, hard.cols());
    }

    /**
     * UT-B-06: the Easy board has 4 protection squares (FR-17, table 1).
     */
    @Test
    void easyBoardHasFourProtectionSquares() {
        assertEquals(4, easy.countSquaresOfType(Square.Type.STAR));
    }

    /**
     * UT-B-07: the Hard board has 12 protection squares (FR-17, table 1).
     */
    @Test
    void hardBoardHasTwelveProtectionSquares() {
        assertEquals(12, hard.countSquaresOfType(Square.Type.STAR));
    }

    /**
     * UT-B-08: the Easy board has no question squares (FR-17, table 1).
     */
    @Test
    void easyBoardHasNoQuestionSquares() {
        assertEquals(0, easy.countSquaresOfType(Square.Type.QUESTION));
    }

    /**
     * UT-B-09: the Medium board has 6 question squares (FR-17, table 1).
     */
    @Test
    void mediumBoardHasSixQuestionSquares() {
        assertEquals(6, medium.countSquaresOfType(Square.Type.QUESTION));
    }

    /**
     * UT-B-10: 2 of the Medium board's question squares ask hard questions (FR-17, table 1: 2 easy, 2 medium,
     * 2 hard).
     */
    @Test
    void mediumBoardHasTwoHardQuestionSquares() {
        assertEquals(2, questionSquaresOfLevel(medium, Game.Level.HARD));
    }

    /**
     * UT-B-11: the Hard board has 3 surprise squares (FR-17, table 1).
     */
    @Test
    void hardBoardHasThreeSurpriseSquares() {
        assertEquals(3, hard.countSquaresOfType(Square.Type.SURPRISE));
    }

    /**
     * UT-B-12: every level keeps exactly 4 start squares; the Hard board is checked (FR-15, table 1).
     */
    @Test
    void hardBoardKeepsFourStartSquares() {
        assertEquals(4, hard.countSquaresOfType(Square.Type.START));
    }

    /**
     * UT-B-13: the path of a player starts on that player's own start square (FR-15).
     */
    @Test
    void pathStartsOnTheOwnStartSquare() {
        assertSame(easy.startSquare(Board.Seat.TOP_LEFT), easy.pathFor(Board.Seat.TOP_LEFT).get(0));
    }

    /**
     * UT-B-14: the path of a player ends in the center (FR-14).
     */
    @Test
    void pathEndsInTheCenter() {
        List<Square> path = medium.pathFor(Board.Seat.BOTTOM_RIGHT);
        assertEquals(Square.Type.FINISH, path.get(path.size() - 1).type());
    }

    /**
     * UT-B-15: the protection squares are placed at random in every new game: a board built with another seed has
     * them in other places (FR-16).
     */
    @Test
    void protectionSquaresMoveFromGameToGame() {
        Board other = Board.build(Game.Level.EASY, new SplittableRandom(8));
        assertNotEquals(starPlaces(easy), starPlaces(other));
    }

    /**
     * @return the places of the protection squares on the shared track
     */
    private static List<Integer> starPlaces(Board board) {
        List<Integer> places = new ArrayList<>();
        for (int i = 0; i < board.sharedTrack().size(); i++) {
            if (board.sharedTrack().get(i).type() == Square.Type.STAR) {
                places.add(i);
            }
        }
        return places;
    }
}
