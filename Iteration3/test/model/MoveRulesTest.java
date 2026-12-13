package model;

import java.util.List;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of the class {@link Move}: the moves a roll allows, eating, Double Blocks and the moves of a question
 * or surprise square (FR-24, FR-33–37, FR-39). Two players sit in opposite corners: Green and Blue.
 * Test IDs UT-M-01 to UT-M-12 of the tests document (iteration3_tests_Panther).
 */
class MoveRulesTest {

    private Game game;
    private Player green;
    private Player blue;

    /**
     * A two-player Easy game: Green top-left, Blue bottom-right, every panther in its castle.
     */
    @BeforeEach
    void setUp() {
        game = TestGames.game(new ScriptedTestDice(), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        green = TestGames.player(game, Board.Seat.TOP_LEFT);
        blue = TestGames.player(game, Board.Seat.BOTTOM_RIGHT);
    }

    private Piece g(int i) {
        return green.pieces().get(i);
    }

    private Piece b(int i) {
        return blue.pieces().get(i);
    }

    /**
     * @return the first index on Green's path, from {@code from} on, of a square of this type
     */
    private int indexOfType(int from, Square.Type type) {
        for (int i = from; i < g(0).path().size(); i++) {
            if (g(0).path().get(i).type() == type) {
                return i;
            }
        }
        throw new IllegalStateException("No " + type + " square after " + from);
    }

    /**
     * UT-M-01: with every panther in the castle, a 6 lets one panther out onto its start square (FR-24).
     */
    @Test
    void sixReleasesAPantherFromTheCastle() {
        List<Move> moves = Move.legalMoves(green, Dice.Roll.stepOnly(6), game.players());
        assertEquals(4, moves.size(), "each of the four castle panthers may come out");
        assertEquals(Move.Kind.RELEASE, moves.get(0).kind());
        assertEquals(0, moves.get(0).to(), "onto the start square, index 0");
    }

    /**
     * UT-M-02: with every panther in the castle, a roll below 6 allows no move (FR-24).
     */
    @Test
    void noSixNoMoveFromTheCastle() {
        for (int step = 1; step <= 5; step++) {
            assertTrue(Move.legalMoves(green, Dice.Roll.stepOnly(step), game.players()).isEmpty(), "step " + step);
        }
    }

    /**
     * UT-M-03: a panther on the board moves forward by the whole roll (FR-26).
     */
    @Test
    void pantherMovesByTheWholeRoll() {
        g(0).setProgress(5);
        List<Move> moves = Move.legalMoves(green, Dice.Roll.stepOnly(4), game.players());
        assertEquals(1, moves.size());
        assertEquals(9, moves.get(0).to());
    }

    /**
     * UT-M-04: the finish needs the exact count; a larger roll does not move the panther (FR-39).
     */
    @Test
    void finishNeedsTheExactCount() {
        Piece piece = g(0);
        piece.setProgress(piece.lastIndex() - 3);
        assertTrue(Move.legalMoves(green, Dice.Roll.stepOnly(5), game.players()).isEmpty(), "5 is too many");
        assertEquals(piece.lastIndex(), Move.legalMoves(green, Dice.Roll.stepOnly(3), game.players()).get(0).to(),
                "exactly 3 reaches the finish");
    }

    /**
     * UT-M-05: a panther that stops on a regular square with one opponent panther eats it (FR-33).
     */
    @Test
    void loneOpponentOnARegularSquareIsEaten() {
        int index = indexOfType(5, Square.Type.REGULAR);
        TestGames.place(b(0), g(0).path().get(index));
        g(0).setProgress(index);
        assertEquals(List.of(b(0)), Move.capturedBy(g(0), game.players()));
    }

    /**
     * UT-M-06: on a protected square nobody is eaten (FR-34).
     */
    @Test
    void nobodyIsEatenOnAProtectedSquare() {
        Square start = b(0).path().get(0);
        int index = g(0).path().indexOf(start);
        TestGames.place(b(0), start);
        g(0).setProgress(index);
        assertTrue(start.isProtected());
        assertTrue(Move.capturedBy(g(0), game.players()).isEmpty());
    }

    /**
     * UT-M-07: two opponent panthers on one square are a Double Block and are not eaten (FR-33, FR-35).
     */
    @Test
    void doubleBlockIsNotEaten() {
        int index = indexOfType(5, Square.Type.REGULAR);
        Square square = g(0).path().get(index);
        TestGames.place(b(0), square);
        TestGames.place(b(1), square);
        g(0).setProgress(index);
        assertTrue(Move.capturedBy(g(0), game.players()).isEmpty());
    }

    /**
     * UT-M-08: a panther's own team mates on its square are never eaten (FR-33).
     */
    @Test
    void ownPanthersAreNeverEaten() {
        int index = indexOfType(5, Square.Type.REGULAR);
        g(1).setProgress(index);
        g(0).setProgress(index);
        assertTrue(Move.capturedBy(g(0), game.players()).isEmpty());
    }

    /**
     * UT-M-09: an opponent Double Block cannot be passed; the panther stops right before it (FR-35, FR-36).
     */
    @Test
    void blockedPantherStopsRightBeforeTheBlock() {
        Square square = g(0).path().get(20);
        TestGames.place(b(0), square);
        TestGames.place(b(1), square);
        g(0).setProgress(17);
        List<Move> moves = Move.legalMoves(green, Dice.Roll.stepOnly(5), game.players());
        assertEquals(1, moves.size());
        assertEquals(Move.Kind.STOP_BEFORE_BLOCK, moves.get(0).kind());
        assertEquals(19, moves.get(0).to());
    }

    /**
     * UT-M-10: a castle panther cannot come out while an opponent's Double Block stands on its start square (FR-25).
     */
    @Test
    void doubleBlockOnTheStartSquareKeepsThePantherIn() {
        Square start = g(0).path().get(0);
        TestGames.place(b(0), start);
        TestGames.place(b(1), start);
        assertTrue(Move.legalMoves(green, Dice.Roll.stepOnly(6), game.players()).isEmpty());
    }

    /**
     * UT-M-11: a question moving a panther back stops at its own start square, not in the castle (FR-37).
     */
    @Test
    void movingBackStopsAtTheStartSquare() {
        g(0).setProgress(1);
        assertEquals(0, Move.progressAfterEffect(g(0), -3, game.players()));
    }

    /**
     * UT-M-12: a question moving a panther forward past the finish does not move it at all (FR-39).
     */
    @Test
    void movingForwardPastTheFinishDoesNotMove() {
        Piece piece = g(0);
        piece.setProgress(piece.lastIndex() - 1);
        assertEquals(piece.lastIndex() - 1, Move.progressAfterEffect(piece, 2, game.players()));
        assertEquals(piece.lastIndex(), Move.progressAfterEffect(piece, 1, game.players()));
    }
}
