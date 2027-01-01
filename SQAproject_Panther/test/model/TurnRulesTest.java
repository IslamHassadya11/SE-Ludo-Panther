package model;

import java.util.List;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of the turns of the class {@link Game}: who plays, when a player rolls again, when the turn passes,
 * eating, the end of the game and its ranking (FR-19, FR-24, FR-27–29, FR-33, FR-41, FR-54). The dice are a stub
 * ({@link ScriptedDice}) that returns the rolls each test chooses, so nothing depends on chance. Each test
 * checks one thing. Test IDs UT-T-01 to UT-T-14 of the tests document (iteration3_tests_Panther).
 */
class TurnRulesTest {

    private ScriptedDice dice;
    private Game game;
    private Player green;
    private Player blue;

    /**
     * Fixture: a two-player Easy game, Green top-left and Blue bottom-right, every panther in its castle. Green
     * plays first.
     */
    @BeforeEach
    void setUp() {
        dice = new ScriptedDice();
        game = GameFixtures.game(dice, Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        green = GameFixtures.player(game, Board.Seat.TOP_LEFT);
        blue = GameFixtures.player(game, Board.Seat.BOTTOM_RIGHT);
    }

    /**
     * Rolls a 6 and brings Green's panther {@code i} out of the castle.
     */
    private void sixAndRelease(int i) {
        game.roll();
        game.move(green.pieces().get(i));
    }

    /**
     * Puts Green's panthers 2–4 in the center and panther 1 one square before it.
     */
    private void greenOneSquareFromTheEnd() {
        for (int i = 1; i < 4; i++) {
            Piece piece = green.pieces().get(i);
            piece.setProgress(piece.lastIndex());
        }
        Piece last = green.pieces().get(0);
        last.setProgress(last.lastIndex() - 1);
    }

    /**
     * UT-T-01: a new game waits for the first player to roll.
     */
    @Test
    void newGameWaitsForARoll() {
        assertEquals(Game.Phase.AWAITING_ROLL, game.phase());
    }

    /**
     * UT-T-02: after a 6 the player chooses a panther to move (FR-24).
     */
    @Test
    void sixLetsThePlayerChooseAMove() {
        dice.steps(6);
        game.roll();
        assertEquals(Game.Phase.AWAITING_MOVE, game.phase());
    }

    /**
     * UT-T-03: after moving with a 6 the same player rolls again (FR-27).
     */
    @Test
    void sixGivesAnotherRoll() {
        dice.steps(6);
        sixAndRelease(0);
        assertSame(green, game.currentPlayer());
    }

    /**
     * UT-T-04: with every panther in the castle, a 3 shows the message that no panther can move (FR-29).
     */
    @Test
    void noLegalMoveShowsAMessage() {
        dice.steps(3);
        game.roll();
        assertEquals(Game.TurnNotice.Kind.NO_LEGAL_MOVE, game.notice().orElseThrow().kind());
    }

    /**
     * UT-T-05: after that message the turn passes to the next player (FR-19, FR-29).
     */
    @Test
    void turnPassesAfterTheMessage() {
        dice.steps(3);
        game.roll();
        game.acknowledgeNotice();
        assertSame(blue, game.currentPlayer());
    }

    /**
     * UT-T-06: after a move with a roll below 6 the turn passes to the next player (FR-19).
     */
    @Test
    void moveBelowSixPassesTheTurn() {
        dice.steps(3);
        green.pieces().get(0).setProgress(5);
        game.roll();
        game.move(green.pieces().get(0));
        assertSame(blue, game.currentPlayer());
    }

    /**
     * UT-T-07: the third 6 in a row is cancelled and a message says so (FR-28).
     */
    @Test
    void thirdSixInARowIsCancelled() {
        dice.steps(6, 6, 6);
        sixAndRelease(0);
        sixAndRelease(1);
        game.roll();
        assertEquals(Game.TurnNotice.Kind.THIRD_SIX, game.notice().orElseThrow().kind());
    }

    /**
     * UT-T-08: after the third 6 the turn passes to the next player (FR-28).
     */
    @Test
    void turnPassesAfterTheThirdSix() {
        dice.steps(6, 6, 6);
        sixAndRelease(0);
        sixAndRelease(1);
        game.roll();
        game.acknowledgeNotice();
        assertSame(blue, game.currentPlayer());
    }

    /**
     * UT-T-09: a panther that is eaten goes back to its castle (FR-33).
     */
    @Test
    void eatenPantherGoesBackToTheCastle() {
        dice.steps(3);
        Piece mover = green.pieces().get(0);
        Piece victim = blue.pieces().get(0);
        int landing = GameFixtures.regularIndexFrom(mover, 20);
        mover.setProgress(landing - 3);
        GameFixtures.place(victim, mover.path().get(landing));
        game.roll();
        game.move(mover);
        assertTrue(victim.isInCastle());
    }

    /**
     * UT-T-10: eating does not give another roll; the turn passes (FR-27).
     */
    @Test
    void eatingGivesNoExtraRoll() {
        dice.steps(3);
        Piece mover = green.pieces().get(0);
        int landing = GameFixtures.regularIndexFrom(mover, 20);
        mover.setProgress(landing - 3);
        GameFixtures.place(blue.pieces().get(0), mover.path().get(landing));
        game.roll();
        game.move(mover);
        assertSame(blue, game.currentPlayer());
    }

    /**
     * UT-T-11: when all players but one have brought their panthers to the center, the game is over (FR-54).
     */
    @Test
    void gameEndsWhenOnePlayerIsLeft() {
        dice.steps(1);
        greenOneSquareFromTheEnd();
        game.roll();
        game.move(green.pieces().get(0));
        assertTrue(game.isOver());
    }

    /**
     * UT-T-12: the player who finished first takes first place and the player left takes the last place (FR-41,
     * FR-54).
     */
    @Test
    void rankingPutsTheLastPlayerLast() {
        dice.steps(1);
        greenOneSquareFromTheEnd();
        game.roll();
        game.move(green.pieces().get(0));
        assertEquals(List.of(green, blue), game.ranking());
    }

    /**
     * UT-T-13: rolling again before moving is refused (expected exception).
     */
    @Test
    void rollingTwiceWithoutMovingIsRefused() {
        dice.steps(3, 3);
        green.pieces().get(0).setProgress(5);
        game.roll();
        assertThrows(IllegalStateException.class, game::roll);
    }

    /**
     * UT-T-14: a new round starts when the turn comes back to the first player (FR-19).
     */
    @Test
    void newRoundStartsWhenTheTurnComesBack() {
        dice.steps(3, 3);
        game.roll();
        game.acknowledgeNotice();
        game.roll();
        game.acknowledgeNotice();
        assertEquals(2, game.round());
    }
}
