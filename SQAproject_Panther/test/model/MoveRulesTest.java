package model;

import java.util.List;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of the class {@link Move}: the moves a roll allows, eating, Double Blocks and the moves of a question
 * or surprise square (FR-24–26, FR-33–37, FR-39). Two players sit in opposite corners: Green and Blue.
 * Each test checks one thing. Test IDs UT-M-01 to UT-M-17 of the tests document (iteration3_tests_Panther).
 */
class MoveRulesTest {

    private Game game;
    private Player green;
    private Player blue;

    /**
     * Fixture: a two-player Easy game, Green top-left and Blue bottom-right, every panther in its castle.
     */
    @BeforeEach
    void setUp() {
        game = GameFixtures.game(new ScriptedDice(), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        green = GameFixtures.player(game, Board.Seat.TOP_LEFT);
        blue = GameFixtures.player(game, Board.Seat.BOTTOM_RIGHT);
    }

    private Piece g(int i) {
        return green.pieces().get(i);
    }

    private Piece b(int i) {
        return blue.pieces().get(i);
    }

    private List<Move> movesOf(int step) {
        return Move.legalMoves(green, Dice.Roll.stepOnly(step), game.players());
    }

    /**
     * @return the first index on Green's path, from {@code from} on, of a regular square
     */
    private int regularFrom(int from) {
        return GameFixtures.regularIndexFrom(g(0), from);
    }

    /**
     * UT-M-01: with every panther in the castle, a 6 offers one move for each of the four panthers (FR-24).
     */
    @Test
    void sixOffersAMoveForEveryCastlePanther() {
        assertEquals(4, movesOf(6).size());
    }

    /**
     * UT-M-02: every move that a 6 offers from the castle brings the panther out onto its start square (FR-24).
     */
    @Test
    void sixBringsThePantherOntoItsStartSquare() {
        List<String> moves = movesOf(6).stream().map(m -> m.kind() + " to " + m.to()).toList();
        assertEquals(List.of("RELEASE to 0", "RELEASE to 0", "RELEASE to 0", "RELEASE to 0"), moves);
    }

    /**
     * UT-M-03: with every panther in the castle, a 5 (the highest roll below 6) allows no move (FR-24).
     */
    @Test
    void fiveAllowsNoMoveFromTheCastle() {
        assertTrue(movesOf(5).isEmpty());
    }

    /**
     * UT-M-04: with every panther in the castle, a 1 (the lowest roll) allows no move (FR-24).
     */
    @Test
    void oneAllowsNoMoveFromTheCastle() {
        assertTrue(movesOf(1).isEmpty());
    }

    /**
     * UT-M-05: a panther on the board moves forward by the whole roll (FR-26).
     */
    @Test
    void pantherMovesByTheWholeRoll() {
        g(0).setProgress(5);
        assertEquals(9, movesOf(4).get(0).to());
    }

    /**
     * UT-M-06: three squares before the center, a 5 is too many and the panther cannot move (FR-39).
     */
    @Test
    void tooBigARollDoesNotReachTheCenter() {
        g(0).setProgress(g(0).lastIndex() - 3);
        assertTrue(movesOf(5).isEmpty());
    }

    /**
     * UT-M-07: three squares before the center, exactly 3 brings the panther into the center (FR-39).
     */
    @Test
    void exactRollReachesTheCenter() {
        g(0).setProgress(g(0).lastIndex() - 3);
        assertEquals(g(0).lastIndex(), movesOf(3).get(0).to());
    }

    /**
     * UT-M-08: a panther that stops on a regular square with one opponent panther eats it (FR-33).
     */
    @Test
    void loneOpponentOnARegularSquareIsEaten() {
        int index = regularFrom(5);
        GameFixtures.place(b(0), g(0).path().get(index));
        g(0).setProgress(index);
        assertEquals(List.of(b(0)), Move.capturedBy(g(0), game.players()));
    }

    /**
     * UT-M-09: on a protected square (here Blue's start square) nobody is eaten (FR-34).
     */
    @Test
    void nobodyIsEatenOnAProtectedSquare() {
        Square blueStart = b(0).path().get(0);
        GameFixtures.place(b(0), blueStart);
        g(0).setProgress(g(0).path().indexOf(blueStart));
        assertTrue(Move.capturedBy(g(0), game.players()).isEmpty());
    }

    /**
     * UT-M-10: two opponent panthers on one square are a Double Block and are not eaten (FR-33, FR-35).
     */
    @Test
    void doubleBlockIsNotEaten() {
        Square square = g(0).path().get(regularFrom(5));
        GameFixtures.place(b(0), square);
        GameFixtures.place(b(1), square);
        GameFixtures.place(g(0), square);
        assertTrue(Move.capturedBy(g(0), game.players()).isEmpty());
    }

    /**
     * UT-M-11: a panther's own team mates on its square are never eaten (FR-33).
     */
    @Test
    void ownPanthersAreNeverEaten() {
        int index = regularFrom(5);
        g(1).setProgress(index);
        g(0).setProgress(index);
        assertTrue(Move.capturedBy(g(0), game.players()).isEmpty());
    }

    /**
     * UT-M-12: a panther that would pass an opponent Double Block gets a move of the kind "stop before the block"
     * (FR-35, FR-36).
     */
    @Test
    void doubleBlockAheadGivesAStopBeforeTheBlockMove() {
        Square square = g(0).path().get(20);
        GameFixtures.place(b(0), square);
        GameFixtures.place(b(1), square);
        g(0).setProgress(17);
        assertEquals(Move.Kind.STOP_BEFORE_BLOCK, movesOf(5).get(0).kind());
    }

    /**
     * UT-M-13: that move stops on the square right before the block (FR-36).
     */
    @Test
    void pantherStopsRightBeforeTheBlock() {
        Square square = g(0).path().get(20);
        GameFixtures.place(b(0), square);
        GameFixtures.place(b(1), square);
        g(0).setProgress(17);
        assertEquals(19, movesOf(5).get(0).to());
    }

    /**
     * UT-M-14: a castle panther cannot come out while an opponent's Double Block stands on its start square (FR-25).
     */
    @Test
    void doubleBlockOnTheStartSquareKeepsThePantherIn() {
        Square start = g(0).path().get(0);
        GameFixtures.place(b(0), start);
        GameFixtures.place(b(1), start);
        assertTrue(movesOf(6).isEmpty());
    }

    /**
     * UT-M-15: a question moving a panther 3 back from square 1 stops at its own start square, not in the castle
     * (FR-37).
     */
    @Test
    void movingBackStopsAtTheStartSquare() {
        g(0).setProgress(1);
        assertEquals(0, Move.progressAfterEffect(g(0), -3, game.players()));
    }

    /**
     * UT-M-16: one square before the center, a question moving the panther 2 forward does not move it (FR-39).
     */
    @Test
    void movingForwardPastTheCenterDoesNotMove() {
        g(0).setProgress(g(0).lastIndex() - 1);
        assertEquals(g(0).lastIndex() - 1, Move.progressAfterEffect(g(0), 2, game.players()));
    }

    /**
     * UT-M-17: one square before the center, a question moving the panther 1 forward brings it into the center
     * (FR-39).
     */
    @Test
    void movingForwardExactlyReachesTheCenter() {
        g(0).setProgress(g(0).lastIndex() - 1);
        assertEquals(g(0).lastIndex(), Move.progressAfterEffect(g(0), 1, game.players()));
    }
}
