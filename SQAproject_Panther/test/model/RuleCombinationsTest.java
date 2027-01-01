package model;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Edge cases where two or more rules meet (FR-24–53): a surprise or an answer that moves a piece onto another question
 * or surprise square, eating and Double Blocks during those moves, the backward limit, a surprise after a 6, the last
 * piece reaching home through a surprise, and the "move an opponent back" event. Each test builds the exact situation
 * on a Medium or Hard board with scripted dice, scripted surprises and a fixed question whose right answer is the first
 * one, so every run gives the same result.
 */
class RuleCombinationsTest {

    private static final List<String> ANSWERS = List.of("Model", "View", "Controller", "Router");
    private static final int RIGHT = 0;
    private static final int WRONG = 1;

    /** A surprise square with a square without effect right before it. */
    private static final Pattern SURPRISE_AFTER_A_QUIET_SQUARE = (path, i) -> is(path, i, Square.Type.SURPRISE)
            && quiet(path, i - 1, i - 1);

    // ------------------------------------------------------------------ chains of square effects (FR-40)

    /**
     * The "back 3" surprise that ends on a question square asks a question of that square's difficulty, and the answer
     * moves the piece again (FR-40, FR-43, FR-51).
     */
    @Test
    void backThreeSurpriseOntoQuestionAsksIt() {
        for (Game.Level level : List.of(Game.Level.MEDIUM, Game.Level.HARD)) {
            Table t = table(level, 2, (path, i) -> is(path, i, Square.Type.SURPRISE)
                    && is(path, i - 3, Square.Type.QUESTION) && quiet(path, i - 2, i - 1)
                    && quiet(path, i - 3 - steps(path, i - 3), i - 3 - steps(path, i - 3)));
            Piece piece = t.landOn(1, Surprise.BACK_THREE);
            t.game.acknowledgeSurprise();
            assertEquals(t.at - 3, piece.progress(), level + ": the piece went back 3 squares");
            assertEquals(Game.Phase.AWAITING_ANSWER, t.game.phase(), level + ": the question square asks its question");
            assertEquals(piece.currentSquare().questionLevel(), t.game.question().orElseThrow().level());
            t.game.answer(WRONG);
            t.game.continueAfterAnswer();
            assertEquals(t.at - 3 - steps(piece.path(), t.at - 3), piece.progress(),
                    level + ": the wrong answer moved it");
            assertSame(t.game.players().get(1), t.game.currentPlayer(), level + ": the turn passed after the chain");
        }
    }

    /**
     * The "back 3" surprise that ends on another surprise square draws a new surprise there (FR-40, FR-51).
     */
    @Test
    void backThreeSurpriseOntoSurpriseDrawsAgain() {
        Table t = table(Game.Level.HARD, 2, (path, i) -> is(path, i, Square.Type.SURPRISE)
                && is(path, i - 3, Square.Type.SURPRISE) && quiet(path, i - 2, i - 1));
        Piece piece = t.landOn(1, Surprise.BACK_THREE, Surprise.LOSE_NEXT_TURN);
        t.game.acknowledgeSurprise();
        assertEquals(t.at - 3, piece.progress());
        assertEquals(Game.Phase.SHOWING_SURPRISE, t.game.phase(), "the second surprise square draws its own surprise");
        assertEquals(Surprise.LOSE_NEXT_TURN, t.game.surprise().orElseThrow().surprise());
        t.game.acknowledgeSurprise();
        assertTrue(t.game.losesNextTurn(piece.owner()));
        assertSame(t.game.players().get(1), t.game.currentPlayer());
    }

    /**
     * A wrong answer that ends on a surprise square draws a surprise (FR-40, FR-43).
     */
    @Test
    void wrongAnswerOntoSurpriseDrawsIt() {
        Table t = table(Game.Level.HARD, 2, (path, i) -> is(path, i, Square.Type.QUESTION)
                && is(path, i - steps(path, i), Square.Type.SURPRISE) && quiet(path, i - steps(path, i) + 1, i - 1));
        Piece piece = t.landOn(1, Surprise.LOSE_NEXT_TURN);
        assertEquals(Game.Phase.AWAITING_ANSWER, t.game.phase());
        int steps = t.game.question().orElseThrow().steps();
        t.game.answer(WRONG);
        t.game.continueAfterAnswer();
        assertEquals(t.at - steps, piece.progress());
        assertEquals(Game.Phase.SHOWING_SURPRISE, t.game.phase(), "the surprise square draws a surprise");
    }

    /**
     * A right answer that ends on another question square asks a new question (FR-40, FR-43).
     */
    @Test
    void rightAnswerOntoQuestionAsksAgain() {
        Table t = table(Game.Level.HARD, 2, (path, i) -> is(path, i, Square.Type.QUESTION)
                && is(path, i + steps(path, i), Square.Type.QUESTION) && quiet(path, i - 1, i - 1)
                && quiet(path, i + 1, i + steps(path, i) - 1));
        Piece piece = t.landOn(1);
        int steps = t.game.question().orElseThrow().steps();
        t.game.answer(RIGHT);
        t.game.continueAfterAnswer();
        assertEquals(t.at + steps, piece.progress());
        assertEquals(Game.Phase.AWAITING_ANSWER, t.game.phase(), "the next question square asks its question");
    }

    /**
     * A right answer that ends on a surprise square draws a surprise (FR-40, FR-43).
     */
    @Test
    void rightAnswerOntoSurpriseDrawsIt() {
        Table t = table(Game.Level.HARD, 2, (path, i) -> is(path, i, Square.Type.QUESTION)
                && is(path, i + steps(path, i), Square.Type.SURPRISE) && quiet(path, i - 1, i - 1)
                && quiet(path, i + 1, i + steps(path, i) - 1));
        Piece piece = t.landOn(1, Surprise.EXTRA_ROLL);
        t.game.answer(RIGHT);
        t.game.continueAfterAnswer();
        assertEquals(Game.Phase.SHOWING_SURPRISE, t.game.phase());
        t.game.acknowledgeSurprise();
        assertSame(piece.owner(), t.game.currentPlayer(), "the extra roll of the second square is played at once");
        assertTrue(t.game.nextRollIsBonus());
    }

    /**
     * A chain of effects after a 6 ends with the extra roll of the 6, by the same player (FR-27, FR-40).
     */
    @Test
    void chainAfterASixEndsWithTheExtraRoll() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.SURPRISE)
                && is(path, i - 3, Square.Type.QUESTION) && quiet(path, i - 6, i - 4) && quiet(path, i - 2, i - 1)
                && i - 6 > 0);
        Piece piece = t.mover().pieces().get(0);
        piece.setProgress(t.at - 6);
        t.dice.add(new Dice.Roll(6, 2));
        t.surprises.add(Surprise.BACK_THREE);
        t.game.roll();
        t.game.move(piece);
        t.game.acknowledgeSurprise();
        t.game.answer(WRONG);
        t.game.continueAfterAnswer();
        assertEquals(Game.Phase.AWAITING_ROLL, t.game.phase());
        assertSame(piece.owner(), t.game.currentPlayer(), "the 6 still gives another roll after the chain");
    }

    // ------------------------------------------------------------------ eating and blocks during effects

    /**
     * The "back 3" surprise that ends on an unprotected square with a lone opponent eats it (FR-33, FR-51).
     */
    @Test
    void backThreeSurpriseEatsALoneOpponent() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.SURPRISE)
                && is(path, i - 3, Square.Type.REGULAR) && quiet(path, i - 2, i - 1));
        Piece opponent = t.opponentOn(t.at - 3);
        Piece piece = t.landOn(1, Surprise.BACK_THREE);
        t.game.acknowledgeSurprise();
        assertEquals(t.at - 3, piece.progress());
        assertTrue(opponent.isInCastle(), "the lone opponent was eaten");
    }

    /**
     * The "back 3" surprise that ends on a question square with a lone opponent first eats it and then asks the
     * question (FR-40).
     */
    @Test
    void backThreeSurpriseOntoQuestionEatsFirstThenAsks() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.SURPRISE)
                && is(path, i - 3, Square.Type.QUESTION) && quiet(path, i - 2, i - 1));
        Piece opponent = t.opponentOn(t.at - 3);
        t.landOn(1, Surprise.BACK_THREE);
        t.game.acknowledgeSurprise();
        assertTrue(opponent.isInCastle(), "the lone opponent was eaten first");
        assertEquals(Game.Phase.AWAITING_ANSWER, t.game.phase(), "then the question is asked");
    }

    /**
     * The "back 3" surprise cannot stop on or pass an opponent's Double Block: the piece stops just before it
     * (FR-35, FR-51).
     */
    @Test
    void backThreeSurpriseStopsBeforeADoubleBlock() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.SURPRISE)
                && quiet(path, i - 2, i - 1) && is(path, i - 2, Square.Type.REGULAR));
        t.opponentOn(t.at - 2);
        t.opponentOn(t.at - 2);
        Piece piece = t.landOn(1, Surprise.BACK_THREE);
        t.game.acknowledgeSurprise();
        assertEquals(t.at - 1, piece.progress(), "the piece stopped right before the Double Block");
    }

    /**
     * A backward effect stops at the piece's own start square; on the start square it does not move at all, and the
     * turn passes (FR-37, FR-43, FR-51).
     */
    @Test
    void backwardEffectsStopAtTheOwnStartSquare() {
        Table t = testTable(Game.Level.HARD);
        Piece piece = t.mover().pieces().get(0);
        assertTrue(t.game.testControls().placePiece(piece, 1).isDone());
        t.game.testControls().drawSurprise(Surprise.BACK_THREE);
        t.game.acknowledgeSurprise();
        assertEquals(0, piece.progress(), "back 3 from the second square stops on the start square");
        assertSame(t.game.players().get(1), t.game.currentPlayer());

        Table u = testTable(Game.Level.HARD);
        Piece other = u.mover().pieces().get(0);
        u.game.testControls().placePiece(other, 0);
        u.game.testControls().askQuestion(Game.Level.HARD);
        u.game.answer(WRONG);
        u.game.continueAfterAnswer();
        assertEquals(0, other.progress(), "a wrong answer on the start square does not move the piece");
        assertSame(u.game.players().get(1), u.game.currentPlayer());
    }

    /**
     * A right answer cannot pass an opponent's Double Block right in front: the piece stays, and the turn passes
     * (FR-35, FR-43).
     */
    @Test
    void rightAnswerBlockedRightInFrontDoesNotMove() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.QUESTION)
                && quiet(path, i - 1, i - 1) && is(path, i + 1, Square.Type.REGULAR));
        t.opponentOn(t.at + 1);
        t.opponentOn(t.at + 1);
        Piece piece = t.landOn(1);
        t.game.answer(RIGHT);
        t.game.continueAfterAnswer();
        assertEquals(t.at, piece.progress());
        assertSame(t.game.players().get(1), t.game.currentPlayer());
    }

    /**
     * A piece that stops right before a Double Block because no full move exists still gets the effect of the square
     * it stops on (FR-36, FR-40).
     */
    @Test
    void stoppingBeforeABlockOnAQuestionSquareAsksIt() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.QUESTION)
                && quiet(path, i - 1, i - 1) && is(path, i + 1, Square.Type.REGULAR));
        t.opponentOn(t.at + 1);
        t.opponentOn(t.at + 1);
        Piece piece = t.mover().pieces().get(0);
        piece.setProgress(t.at - 1);
        t.dice.add(new Dice.Roll(3, 2));
        t.game.roll();
        assertEquals(Move.Kind.STOP_BEFORE_BLOCK, t.game.legalMoves().get(0).kind());
        t.game.move(piece);
        assertEquals(t.at, piece.progress());
        assertEquals(Game.Phase.AWAITING_ANSWER, t.game.phase());
    }

    // ------------------------------------------------------------------ surprises with other rules

    /**
     * "Jump to the finish" ignores a Double Block in the way (FR-48).
     */
    @Test
    void jumpToFinishIgnoresADoubleBlock() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.SURPRISE)
                && quiet(path, i - 1, i - 1) && is(path, i + 1, Square.Type.REGULAR));
        t.opponentOn(t.at + 1);
        t.opponentOn(t.at + 1);
        Piece piece = t.landOn(1, Surprise.JUMP_TO_FINISH);
        t.game.acknowledgeSurprise();
        assertTrue(piece.isFinished());
    }

    /**
     * "Jump to the finish" with the last piece of the second-to-last player ends the game, with that player first
     * (FR-41, FR-48, FR-54).
     */
    @Test
    void jumpToFinishWithTheLastPieceEndsTheGame() {
        Table t = table(Game.Level.MEDIUM, 2, SURPRISE_AFTER_A_QUIET_SQUARE);
        Player mover = t.mover();
        for (int n = 1; n < 4; n++) {
            mover.pieces().get(n).setProgress(mover.pieces().get(n).lastIndex());
        }
        t.landOn(1, Surprise.JUMP_TO_FINISH);
        t.game.acknowledgeSurprise();
        assertTrue(t.game.isOver());
        assertEquals(List.of(mover, t.game.players().get(1)), t.game.ranking());
    }

    /**
     * When the last piece reaches home through a surprise after a 6, the player has finished, so there is no extra
     * roll: the next player plays (FR-27, FR-41, FR-48).
     */
    @Test
    void jumpToFinishWithTheLastPieceAfterASixPassesTheTurn() {
        Table t = table(Game.Level.MEDIUM, 3, (path, i) -> is(path, i, Square.Type.SURPRISE)
                && quiet(path, i - 6, i - 1) && i - 6 > 0);
        Player mover = t.mover();
        for (int n = 1; n < 4; n++) {
            mover.pieces().get(n).setProgress(mover.pieces().get(n).lastIndex());
        }
        Piece piece = mover.pieces().get(0);
        piece.setProgress(t.at - 6);
        t.dice.add(new Dice.Roll(6, 2));
        t.surprises.add(Surprise.JUMP_TO_FINISH);
        t.game.roll();
        t.game.move(piece);
        t.game.acknowledgeSurprise();
        assertFalse(t.game.isOver());
        assertEquals(List.of(mover), t.game.ranking());
        assertSame(t.game.players().get(1), t.game.currentPlayer());
        assertEquals(Game.Phase.AWAITING_ROLL, t.game.phase());
    }

    /**
     * "Back to the castle" after a 6: the extra roll of the 6 is kept, and a 6 on it can bring the piece out again
     * (FR-24, FR-27, FR-50).
     */
    @Test
    void backToCastleAfterASixKeepsTheExtraRoll() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.SURPRISE)
                && quiet(path, i - 6, i - 1) && i - 6 > 0);
        Piece piece = t.mover().pieces().get(0);
        piece.setProgress(t.at - 6);
        t.dice.add(new Dice.Roll(6, 2)).add(new Dice.Roll(6, 1));
        t.surprises.add(Surprise.BACK_TO_CASTLE);
        t.game.roll();
        t.game.move(piece);
        t.game.acknowledgeSurprise();
        assertTrue(piece.isInCastle());
        assertEquals(Game.Phase.AWAITING_ROLL, t.game.phase());
        assertSame(piece.owner(), t.game.currentPlayer());
        t.game.roll();
        assertTrue(t.game.movablePieces().contains(piece), "a 6 brings the piece out of the castle again");
    }

    /**
     * "Back to the castle" moves only the piece that stopped on the surprise square, not the player's other piece on
     * the same square (FR-35, FR-50).
     */
    @Test
    void backToCastleMovesOnlyThePieceThatArrived() {
        Table t = table(Game.Level.MEDIUM, 2, SURPRISE_AFTER_A_QUIET_SQUARE);
        Piece waiting = t.mover().pieces().get(1);
        waiting.setProgress(t.at);
        Piece piece = t.landOn(1, Surprise.BACK_TO_CASTLE);
        t.game.acknowledgeSurprise();
        assertTrue(piece.isInCastle());
        assertEquals(t.at, waiting.progress());
    }

    /**
     * "Lose the next turn" after a 6: the extra roll of the 6 is lost at once, and the next turn of the player is
     * skipped with a notice (FR-52).
     */
    @Test
    void loseNextTurnAfterASixLosesTheExtraRollAndTheNextTurn() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.SURPRISE)
                && quiet(path, i - 6, i - 1) && i - 6 > 0);
        Player mover = t.mover();
        Player other = t.game.players().get(1);
        Piece piece = mover.pieces().get(0);
        piece.setProgress(t.at - 6);
        t.dice.add(new Dice.Roll(6, 2)).add(new Dice.Roll(2, 2));
        t.surprises.add(Surprise.LOSE_NEXT_TURN);
        t.game.roll();
        t.game.move(piece);
        t.game.acknowledgeSurprise();
        assertSame(other, t.game.currentPlayer(), "the extra roll of the 6 is lost");
        t.game.roll();
        assertEquals(Game.Phase.SHOWING_NOTICE, t.game.phase(), "the other player cannot move");
        t.game.acknowledgeNotice();
        assertEquals(Game.Phase.SHOWING_NOTICE, t.game.phase());
        assertEquals(Game.TurnNotice.Kind.LOST_TURN, t.game.notice().orElseThrow().kind());
        assertSame(mover, t.game.notice().orElseThrow().player());
        t.game.acknowledgeNotice();
        assertSame(other, t.game.currentPlayer(), "the skipped turn goes on to the other player");
        assertFalse(t.game.losesNextTurn(mover), "only one turn is lost");
    }

    /**
     * "Extra roll" after a 6: the extra roll with the UltraBoost die comes first, then the roll of the 6 (FR-27,
     * FR-53).
     */
    @Test
    void extraRollAfterASixGivesBothRolls() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.SURPRISE)
                && quiet(path, i - 6, i - 1) && quiet(path, i + 1, i + 1) && i - 6 > 0);
        Piece piece = t.mover().pieces().get(0);
        piece.setProgress(t.at - 6);
        t.dice.add(new Dice.Roll(6, 2)).add(new Dice.Roll(2, 1));
        t.bonus.add(new Dice.Roll(1, 2));
        t.surprises.add(Surprise.EXTRA_ROLL);
        t.game.roll();
        t.game.move(piece);
        t.game.acknowledgeSurprise();
        assertTrue(t.game.nextRollIsBonus());
        t.game.roll();
        assertTrue(t.game.lastRollWasBonus());
        t.game.move(piece);
        assertEquals(Game.Phase.AWAITING_ROLL, t.game.phase());
        assertSame(piece.owner(), t.game.currentPlayer(), "the roll of the 6 is still owed");
        assertFalse(t.game.nextRollIsBonus());
    }

    /**
     * The extra roll is separate from the run of 6s: a 6 on it releases a piece and gives another extra roll, and it
     * does not break the run, so the next 6 of the normal dice is still the third (FR-28, FR-53).
     */
    @Test
    void extraRollIsSeparateFromTheRunOfSixes() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.SURPRISE)
                && quiet(path, i - 6, i - 1) && i - 6 > 0);
        Player mover = t.mover();
        Piece piece = mover.pieces().get(0);
        piece.setProgress(t.at - 6);
        t.dice.add(new Dice.Roll(6, 1)).add(new Dice.Roll(6, 2)).add(new Dice.Roll(6, 2));
        t.bonus.add(new Dice.Roll(6, 1)).add(new Dice.Roll(2, 1));
        t.surprises.add(Surprise.EXTRA_ROLL);
        t.game.roll();
        t.game.move(mover.pieces().get(1));
        t.game.roll();
        t.game.move(piece);
        t.game.acknowledgeSurprise();
        t.game.roll();
        assertTrue(t.game.lastRollWasBonus());
        t.game.move(mover.pieces().get(2));
        assertTrue(t.game.nextRollIsBonus(), "a 6 on the extra roll gives another extra roll");
        t.game.roll();
        assertEquals(Game.Phase.SHOWING_NOTICE, t.game.phase(), "nothing can move with 2 × 0");
        t.game.acknowledgeNotice();
        t.game.roll();
        assertEquals(Game.TurnNotice.Kind.THIRD_SIX, t.game.notice().orElseThrow().kind(),
                "two 6s, the extra rolls, then a 6: the third 6 in a row is cancelled");
    }

    /**
     * Three 6s in a row on extra rolls: the first two each give another extra roll, the third is cancelled and the
     * turn passes (FR-28, FR-53; staff answer 28).
     */
    @Test
    void thirdSixInARowOfExtraRollsIsCancelled() {
        Table t = table(Game.Level.MEDIUM, 2, SURPRISE_AFTER_A_QUIET_SQUARE);
        Player mover = t.mover();
        t.landOn(1, Surprise.EXTRA_ROLL);
        t.bonus.add(new Dice.Roll(6, 1)).add(new Dice.Roll(6, 1)).add(new Dice.Roll(6, 1));
        t.game.acknowledgeSurprise();
        t.game.roll();
        t.game.move(mover.pieces().get(1));
        assertTrue(t.game.nextRollIsBonus(), "the first 6 gives another extra roll");
        t.game.roll();
        t.game.move(mover.pieces().get(2));
        assertTrue(t.game.nextRollIsBonus(), "the second 6 gives another extra roll");
        t.game.roll();
        assertEquals(Game.TurnNotice.Kind.THIRD_SIX, t.game.notice().orElseThrow().kind());
        t.game.acknowledgeNotice();
        assertSame(t.game.players().get(1), t.game.currentPlayer(), "the third 6 is cancelled and the turn passes");
    }

    /**
     * A player may bring a second panther onto a protected square where a lone opponent stands, forming a Double Block
     * there: the opponent is not eaten and may still leave on its turn (FR-34, FR-35; staff answer 84).
     */
    @Test
    void doubleBlockNextToAnOpponentOnAProtectedSquare() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.STAR) && quiet(path, i - 1, i - 1)
                && quiet(path, i + 1, i + 3));
        Player other = t.game.players().get(1);
        Piece opponent = t.opponentOn(t.at);
        GameFixtures.place(t.mover().pieces().get(1), t.mover().pieces().get(0).path().get(t.at));
        t.landOn(1);
        assertFalse(opponent.isInCastle(), "no eating on a protected square");
        assertSame(other, t.game.currentPlayer());
        int from = opponent.progress();
        t.dice.add(new Dice.Roll(2, 2));
        t.game.roll();
        assertTrue(t.game.movablePieces().contains(opponent), "the opponent may leave the square of the Double Block");
        t.game.move(opponent);
        assertEquals(from + 2, opponent.progress());
    }

    // ------------------------------------------------------------------ "move an opponent back" (FR-49)

    /**
     * The opponent piece moving back cannot pass the moving player's Double Block: it stops just before it
     * (FR-35, FR-49).
     */
    @Test
    void opponentBackStopsBeforeTheMoversDoubleBlock() {
        Table t = table(Game.Level.MEDIUM, 2, SURPRISE_AFTER_A_QUIET_SQUARE);
        Piece victim = t.game.players().get(1).pieces().get(0);
        int j = victimSquare(t, victim);
        Square block = victim.path().get(j - 2);
        GameFixtures.place(t.mover().pieces().get(2), block);
        GameFixtures.place(t.mover().pieces().get(3), block);
        t.landOn(1, Surprise.OPPONENT_BACK);
        t.dice.add(new Dice.Roll(6, 1));
        t.game.acknowledgeSurprise();
        t.game.chooseVictim(victim);
        assertEquals(j - 1, victim.progress(), "3 back, but it stopped right before the Double Block");
    }

    /**
     * The opponent piece moving back follows the rule for eating like every move: on an unprotected square it eats a
     * lone piece of another player, even one of the player who drew the surprise (FR-33, FR-49).
     */
    @Test
    void opponentBackEatsALonePieceWhereItStops() {
        Table t = table(Game.Level.MEDIUM, 2, SURPRISE_AFTER_A_QUIET_SQUARE);
        Piece victim = t.game.players().get(1).pieces().get(0);
        int j = victimSquare(t, victim);
        Piece lone = t.mover().pieces().get(2);
        GameFixtures.place(lone, victim.path().get(j - 1));
        t.landOn(1, Surprise.OPPONENT_BACK);
        t.dice.add(new Dice.Roll(1, 1));
        t.game.acknowledgeSurprise();
        t.game.chooseVictim(victim);
        assertEquals(j - 1, victim.progress());
        assertTrue(lone.isInCastle());
    }

    /**
     * The opponent piece goes back half the step roll, rounded up, but stops at its own start square (FR-37, FR-49).
     */
    @Test
    void opponentBackStopsAtTheVictimsStartSquare() {
        Table t = table(Game.Level.MEDIUM, 2, SURPRISE_AFTER_A_QUIET_SQUARE);
        Piece victim = t.game.players().get(1).pieces().get(0);
        victim.setProgress(1);
        t.landOn(1, Surprise.OPPONENT_BACK);
        t.dice.add(new Dice.Roll(6, 1));
        t.game.acknowledgeSurprise();
        t.game.chooseVictim(victim);
        assertEquals(0, victim.progress());
    }

    /**
     * Pieces that cannot go back are not offered: on their own start, in their home lane, or right after the moving
     * player's Double Block. With no piece to choose, the event is cancelled and the turn passes (FR-35, FR-49).
     */
    @Test
    void opponentBackOffersOnlyPiecesThatCanGoBack() {
        Table t = table(Game.Level.MEDIUM, 2, SURPRISE_AFTER_A_QUIET_SQUARE);
        Player other = t.game.players().get(1);
        Piece onStart = other.pieces().get(0);
        onStart.setProgress(0);
        Piece inLane = other.pieces().get(1);
        inLane.setProgress(inLane.lastIndex() - 2);
        Piece behindBlock = other.pieces().get(2);
        int k = GameFixtures.regularIndexFrom(behindBlock, 10);
        behindBlock.setProgress(k);
        Square blockSquare = behindBlock.path().get(k - 1);
        GameFixtures.place(t.mover().pieces().get(2), blockSquare);
        GameFixtures.place(t.mover().pieces().get(3), blockSquare);
        t.landOn(1, Surprise.OPPONENT_BACK);
        assertTrue(t.game.surprise().orElseThrow().victims().isEmpty());
        t.game.acknowledgeSurprise();
        assertSame(other, t.game.currentPlayer(), "the event is cancelled and the turn passes");
        assertEquals(k, behindBlock.progress());
    }

    /**
     * The opponent piece that goes back onto a question square starts it at once, however it got there: its owner
     * answers, and the answer moves that piece. Then the turn passes as usual (FR-40, FR-42, FR-49; staff answer 68).
     */
    @Test
    void opponentBackOntoAQuestionSquareAsksTheOpponent() {
        Table t = table(Game.Level.MEDIUM, 2, SURPRISE_AFTER_A_QUIET_SQUARE);
        Player other = t.game.players().get(1);
        Piece victim = other.pieces().get(0);
        int q = victimBehind(t, victim, Square.Type.QUESTION);
        t.landOn(1, Surprise.OPPONENT_BACK);
        t.dice.add(new Dice.Roll(1, 1));
        t.game.acknowledgeSurprise();
        t.game.chooseVictim(victim);
        assertEquals(q, victim.progress());
        assertEquals(Game.Phase.AWAITING_ANSWER, t.game.phase(), "the question square asks its question");
        assertEquals(victim.currentSquare().questionLevel(), t.game.question().orElseThrow().level());
        assertSame(other, t.game.playerToAct(), "the opponent must answer");
        assertSame(other, t.game.answer(RIGHT).player(), "the opponent answers");
        t.game.continueAfterAnswer();
        assertEquals(q + steps(victim.path(), q), victim.progress(), "the right answer moved the opponent's piece");
        assertSame(other, t.game.currentPlayer(), "the turn passed as usual");
        assertEquals(Game.Phase.AWAITING_ROLL, t.game.phase());
    }

    /**
     * The opponent piece that goes back onto a surprise square draws a surprise for its owner. An extra roll cannot be
     * rolled in another player's turn, so the opponent rolls it at the start of their next turn, before the normal
     * roll (FR-40, FR-49, FR-53; staff answer 68).
     */
    @Test
    void opponentBackOntoAnExtraRollGivesItInTheOpponentsTurn() {
        Table t = table(Game.Level.MEDIUM, 2, SURPRISE_AFTER_A_QUIET_SQUARE);
        Player mover = t.mover();
        Player other = t.game.players().get(1);
        Piece victim = other.pieces().get(0);
        victimBehind(t, victim, Square.Type.SURPRISE);
        t.landOn(1, Surprise.OPPONENT_BACK, Surprise.EXTRA_ROLL);
        t.dice.add(new Dice.Roll(1, 1));
        t.game.acknowledgeSurprise();
        t.game.chooseVictim(victim);
        Game.SurpriseEvent drawn = t.game.surprise().orElseThrow();
        assertSame(other, drawn.player(), "the surprise is the opponent's");
        assertFalse(drawn.inOwnTurn());
        t.game.acknowledgeSurprise();
        assertSame(other, t.game.currentPlayer(), "the mover's turn ended as usual");
        assertTrue(t.game.nextRollIsBonus(), "the opponent's turn starts with the extra roll");
        t.bonus.add(new Dice.Roll(2, 1));
        t.game.roll();
        assertTrue(t.game.lastRollWasBonus());
        t.game.acknowledgeNotice();
        assertSame(other, t.game.currentPlayer(), "the normal roll of the turn comes next");
        assertFalse(t.game.nextRollIsBonus());
        t.dice.add(new Dice.Roll(2, 1));
        t.game.roll();
        t.game.acknowledgeNotice();
        assertSame(mover, t.game.currentPlayer(), "one extra roll only");
    }

    /**
     * The opponent piece that goes back onto "lose the next turn" makes the opponent skip their next turn, and, as
     * always with this surprise, the turn being played ends: the mover's roll owed for a 6 is lost (FR-27, FR-49,
     * FR-52; staff answer 68).
     */
    @Test
    void opponentBackOntoLoseNextTurnEndsTheTurn() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> is(path, i, Square.Type.SURPRISE)
                && quiet(path, i - 6, i - 1) && i - 6 > 0);
        Player mover = t.mover();
        Player other = t.game.players().get(1);
        Piece victim = other.pieces().get(0);
        victimBehind(t, victim, Square.Type.SURPRISE);
        Piece piece = mover.pieces().get(0);
        piece.setProgress(t.at - 6);
        t.dice.add(new Dice.Roll(6, 2)).add(new Dice.Roll(1, 1));
        t.surprises.add(Surprise.OPPONENT_BACK);
        t.surprises.add(Surprise.LOSE_NEXT_TURN);
        t.game.roll();
        t.game.move(piece);
        t.game.acknowledgeSurprise();
        t.game.chooseVictim(victim);
        assertSame(other, t.game.surprise().orElseThrow().player());
        assertSame(other, t.game.playerToAct(), "the opponent presses OK");
        t.game.acknowledgeSurprise();
        assertEquals(Game.TurnNotice.Kind.LOST_TURN, t.game.notice().orElseThrow().kind(),
                "the roll of the 6 is lost and the turn passes, to the opponent who loses it");
        assertSame(other, t.game.notice().orElseThrow().player());
        t.game.acknowledgeNotice();
        assertSame(mover, t.game.currentPlayer(), "the opponent's turn was skipped");
    }

    /**
     * An extra roll that waits for the opponent's next turn is lost when that turn is skipped: here a third player's
     * panther gets "extra roll" in the first player's turn and another of its panthers gets "lose the next turn" in
     * the second player's turn (FR-52, FR-53; staff answer 68).
     */
    @Test
    void waitingExtraRollIsLostWithTheSkippedTurn() {
        Table t = table(Game.Level.MEDIUM, 3, SURPRISE_AFTER_A_QUIET_SQUARE);
        Player second = t.game.players().get(1);
        Player third = t.game.players().get(2);
        Piece first = third.pieces().get(0);
        victimBehind(t, first, Square.Type.SURPRISE);
        t.landOn(1, Surprise.OPPONENT_BACK, Surprise.EXTRA_ROLL);
        t.dice.add(new Dice.Roll(1, 1));
        t.game.acknowledgeSurprise();
        t.game.chooseVictim(first);
        t.game.acknowledgeSurprise();
        assertSame(second, t.game.currentPlayer());
        // The two surprise squares are free again for the second player's turn.
        t.mover().pieces().get(0).sendToCastle();
        first.sendToCastle();
        Piece mover = second.pieces().get(0);
        placeNextTo(t.game, mover, Square.Type.SURPRISE, -1);
        Piece other = third.pieces().get(1);
        placeNextTo(t.game, other, Square.Type.SURPRISE, 1);
        t.dice.add(new Dice.Roll(1, 2)).add(new Dice.Roll(1, 1));
        t.surprises.add(Surprise.OPPONENT_BACK);
        t.surprises.add(Surprise.LOSE_NEXT_TURN);
        t.game.roll();
        t.game.move(mover);
        t.game.acknowledgeSurprise();
        t.game.chooseVictim(other);
        assertSame(third, t.game.surprise().orElseThrow().player());
        t.game.acknowledgeSurprise();
        assertEquals(Game.TurnNotice.Kind.LOST_TURN, t.game.notice().orElseThrow().kind());
        assertSame(third, t.game.notice().orElseThrow().player());
        t.game.acknowledgeNotice();
        for (int i = 0; i < 2; i++) {
            t.dice.add(new Dice.Roll(2, 1));
            t.game.roll();
            t.game.acknowledgeNotice();
        }
        assertSame(third, t.game.currentPlayer());
        assertFalse(t.game.nextRollIsBonus(), "the extra roll was lost with the skipped turn");
    }

    // ------------------------------------------------------------------ the start square (FR-24, FR-25, FR-34)

    /**
     * A piece coming out of the castle onto its start square does not eat a lone opponent there, because the start
     * square is protected (FR-24, FR-34).
     */
    @Test
    void releaseDoesNotEatOnTheStartSquare() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> true);
        Piece opponent = t.opponentOnSquare(t.mover().pieces().get(0).path().get(0));
        t.dice.add(new Dice.Roll(6, 1));
        t.game.roll();
        t.game.move(t.mover().pieces().get(0));
        assertFalse(opponent.isInCastle());
        assertEquals(0, t.mover().pieces().get(0).progress());
    }

    /**
     * A 6 cannot bring a piece out while an opponent's Double Block stands on the start square, but it still gives
     * another roll (FR-25, FR-27, FR-29).
     */
    @Test
    void blockedStartStillGivesTheExtraRoll() {
        Table t = table(Game.Level.MEDIUM, 2, (path, i) -> true);
        Square start = t.mover().pieces().get(0).path().get(0);
        t.opponentOnSquare(start);
        t.opponentOnSquare(start);
        t.dice.add(new Dice.Roll(6, 2));
        t.game.roll();
        Game.TurnNotice notice = t.game.notice().orElseThrow();
        assertEquals(Game.TurnNotice.Kind.NO_LEGAL_MOVE, notice.kind());
        assertTrue(notice.reasons().contains(Move.NoMoveReason.START_BLOCKED));
        assertTrue(notice.rollsAgain());
    }

    // ------------------------------------------------------------------ whole games with random choices

    /**
     * Many whole games on Medium and Hard boards with random rolls, answers, surprises and choices: no rule
     * combination ever breaks the game. After every step: an unprotected square never holds pieces of two players, no
     * piece stands on an opponent's Double Block, and every game ends with a full ranking (FR-33–35, FR-41, FR-54).
     */
    @Test
    void randomGamesKeepTheRules() {
        for (int seed = 0; seed < 300; seed++) {
            SplittableRandom rng = new SplittableRandom(seed);
            Game.Level level = seed % 2 == 0 ? Game.Level.MEDIUM : Game.Level.HARD;
            int count = 2 + seed % 3;
            Board board = Board.build(level, new SplittableRandom(seed));
            Game game = new Game(level, board, setups(count), Dice.forLevel(level, rng.split()),
                    new Dice.Boosted(rng.split(), Dice.ULTRA_BOOST_FACES), QUESTIONS, () -> Surprise.draw(rng),
                    GameFixtures.FIRST_IN_ORDER, Clock.systemUTC());
            int actions = 0;
            while (!game.isOver()) {
                assertTrue(++actions < 200_000, "game " + seed + " never ends");
                switch (game.phase()) {
                    case AWAITING_ROLL -> game.roll();
                    case AWAITING_MOVE -> {
                        List<Move> moves = game.legalMoves();
                        game.move(moves.get(rng.nextInt(moves.size())).piece());
                    }
                    case AWAITING_ANSWER -> game.answer(rng.nextInt(4));
                    case SHOWING_ANSWER -> game.continueAfterAnswer();
                    case SHOWING_SURPRISE -> game.acknowledgeSurprise();
                    case CHOOSING_VICTIM -> {
                        List<Piece> victims = List.copyOf(game.victimChoices());
                        game.chooseVictim(victims.get(rng.nextInt(victims.size())));
                    }
                    case SHOWING_NOTICE -> game.acknowledgeNotice();
                    default -> fail("unexpected phase " + game.phase());
                }
                checkBoard(game, seed);
            }
            assertEquals(count, game.ranking().size(), "game " + seed + " ranks every player");
        }
    }

    // ------------------------------------------------------------------ helpers

    /** Always the same question, with the right answer first. */
    private static final Question.Source QUESTIONS = level -> new Question(1, "Which MVC part holds the rules?",
            ANSWERS, RIGHT, "The Model keeps the rules.", level, Question.Topic.MVC);

    /**
     * A match on a board found for one test, with scripted dice and surprises.
     *
     * @param game      the match
     * @param at        the path index of the first player's path where the board has the wanted squares
     * @param dice      the normal dice
     * @param bonus     the dice of the extra-roll surprise
     * @param surprises the surprises, in the order they are drawn
     */
    private record Table(Game game, int at, ScriptedDice dice, ScriptedDice bonus, Deque<Surprise> surprises) {

        /**
         * @return the player who plays first
         */
        Player mover() {
            return game.players().get(0);
        }

        /**
         * Puts the first player's first piece {@code back} squares before the wanted square and moves it there with a
         * roll of {@code back} × (2 − 1); the surprises are drawn in the given order.
         */
        Piece landOn(int back, Surprise... drawn) {
            Piece piece = mover().pieces().get(0);
            piece.setProgress(at - back);
            dice.add(new Dice.Roll(back, 2));
            surprises.addAll(List.of(drawn));
            game.roll();
            game.move(piece);
            assertEquals(at, piece.progress());
            return piece;
        }

        /**
         * Puts a piece of the second player, from its castle, on the square at this index of the first player's path.
         */
        Piece opponentOn(int index) {
            return opponentOnSquare(mover().pieces().get(0).path().get(index));
        }

        /**
         * Puts a piece of the second player, from its castle, on a square of its path.
         */
        Piece opponentOnSquare(Square square) {
            Piece piece = game.players().get(1).pieces().stream().filter(Piece::isInCastle).findFirst().orElseThrow();
            GameFixtures.place(piece, square);
            return piece;
        }
    }

    /**
     * Decides whether index {@code i} of the first player's path has the wanted squares around it.
     */
    private interface Pattern {
        boolean at(List<Square> path, int i);
    }

    /**
     * Builds the first board (by seed) whose first player's path has the pattern, at an index the second player's
     * path also reaches around it, and a match on it.
     */
    private static Table table(Game.Level level, int players, Pattern pattern) {
        Board.Seat first = Board.Seat.forPlayers(players).get(0);
        Board.Seat second = Board.Seat.forPlayers(players).get(1);
        for (long seed = 0; seed < 20_000; seed++) {
            Board board = Board.build(level, new SplittableRandom(seed));
            List<Square> path = board.pathFor(first);
            List<Square> other = board.pathFor(second);
            for (int i = 8; i < path.size() - 1 && path.get(i).type() != Square.Type.HOME_LANE; i++) {
                boolean reached = true;
                for (int d = -6; d <= 3; d++) {
                    reached &= other.subList(1, other.size()).contains(path.get(i + d));
                }
                if (reached && pattern.at(path, i)) {
                    return newTable(level, board, players, i, false);
                }
            }
        }
        throw new IllegalStateException("No " + level + " board has this pattern");
    }

    /**
     * A test match of the admin's test mode on a fixed Medium or Hard board.
     */
    private static Table testTable(Game.Level level) {
        return newTable(level, Board.build(level, new SplittableRandom(7)), 2, 0, true);
    }

    private static Table newTable(Game.Level level, Board board, int players, int at, boolean testMode) {
        ScriptedDice dice = new ScriptedDice();
        ScriptedDice bonus = new ScriptedDice();
        Deque<Surprise> surprises = new ArrayDeque<>();
        Game game = testMode
                ? Game.testGame(level, board, setups(players), dice, bonus, QUESTIONS, surprises::remove,
                GameFixtures.FIRST_IN_ORDER, Clock.systemUTC())
                : new Game(level, board, setups(players), dice, bonus, QUESTIONS, surprises::remove,
                GameFixtures.FIRST_IN_ORDER, Clock.systemUTC());
        return new Table(game, at, dice, bonus, surprises);
    }

    private static List<Player.Setup> setups(int players) {
        List<Player.Setup> setups = new ArrayList<>();
        for (Board.Seat seat : Board.Seat.forPlayers(players)) {
            setups.add(new Player.Setup("P " + seat.ordinal(), GameFixtures.colorFor(seat)));
        }
        return setups;
    }

    /**
     * Puts the second player's piece on a regular square of its path with two more regular squares behind it, all on
     * the first player's path too and away from the square the first player lands on; returns its path index.
     */
    private static int victimSquare(Table t, Piece victim) {
        List<Square> moverPath = t.mover().pieces().get(0).path();
        List<Square> path = victim.path();
        for (int j = 8; j < path.size() - 8; j++) {
            boolean ok = true;
            for (int k = j - 3; k <= j; k++) {
                Square square = path.get(k);
                ok &= square.type() == Square.Type.REGULAR && moverPath.contains(square)
                        && Math.abs(moverPath.indexOf(square) - t.at) > 2;
            }
            if (ok) {
                victim.setProgress(j);
                return j;
            }
        }
        throw new IllegalStateException("No regular stretch on the second player's path");
    }

    /**
     * Puts the second player's piece one square after a square of this type on its path, so that going back one
     * square takes it there; returns that square's index. The piece's square, and for a question square the square a
     * right answer leads to, have no effect and are away from the first player's squares.
     */
    private static int victimBehind(Table t, Piece victim, Square.Type type) {
        List<Square> moverPath = t.mover().pieces().get(0).path();
        List<Square> path = victim.path();
        for (int i = 6; i < path.size() - 8; i++) {
            int ahead = type == Square.Type.QUESTION ? i + steps(path, i) : i + 1;
            if (path.get(i).type() == type && path.get(i + 1).type() == Square.Type.REGULAR
                    && path.get(ahead).type() == Square.Type.REGULAR
                    && awayFrom(moverPath, t.at, path.get(i + 1)) && awayFrom(moverPath, t.at, path.get(ahead))) {
                victim.setProgress(i + 1);
                return i;
            }
        }
        throw new IllegalStateException("No such square on the second player's path");
    }

    /**
     * Puts the piece right before ({@code side} −1) or right after ({@code side} 1) a square of this type on its path,
     * so that one step forward or back takes it there. Both squares are free, and the piece starts on a square without
     * effect. Returns that square's index.
     */
    private static int placeNextTo(Game game, Piece piece, Square.Type type, int side) {
        List<Square> path = piece.path();
        for (int i = 6; i < path.size() - 8; i++) {
            Square.Type from = path.get(i + side).type();
            if (path.get(i).type() == type && (from == Square.Type.REGULAR || from == Square.Type.STAR)
                    && free(game, path.get(i)) && free(game, path.get(i + side))) {
                piece.setProgress(i + side);
                return i;
            }
        }
        throw new IllegalStateException("No free " + type + " square on the path");
    }

    /**
     * @return {@code true} if no piece stands on the square
     */
    private static boolean free(Game game, Square square) {
        return game.players().stream().flatMap(p -> p.pieces().stream())
                .noneMatch(p -> p.isOnBoard() && p.currentSquare() == square);
    }

    /**
     * @return {@code true} if the square is not within 6 squares of index {@code at} of the first player's path
     */
    private static boolean awayFrom(List<Square> moverPath, int at, Square square) {
        int index = moverPath.indexOf(square);
        return index < 0 || Math.abs(index - at) > 6;
    }

    /**
     * @return {@code true} if the square at index {@code i} exists and is of this type
     */
    private static boolean is(List<Square> path, int i, Square.Type type) {
        return i > 0 && i < path.size() && path.get(i).type() == type;
    }

    /**
     * @return {@code true} if the squares from {@code a} to {@code b} exist on the shared tracks and have no effect
     */
    private static boolean quiet(List<Square> path, int a, int b) {
        for (int i = a; i <= b; i++) {
            if (i < 0 || i >= path.size()) {
                return false;
            }
            Square.Type type = path.get(i).type();
            if (type == Square.Type.QUESTION || type == Square.Type.SURPRISE || type == Square.Type.HOME_LANE
                    || type == Square.Type.FINISH) {
                return false;
            }
        }
        return true;
    }

    /**
     * @return the steps of the question asked on the square at this index, or a large number if it asks none
     */
    private static int steps(List<Square> path, int i) {
        Game.Level level = i > 0 && i < path.size() ? path.get(i).questionLevel() : null;
        return level == null ? 1_000 : level.answerSteps();
    }

    /**
     * The board rule that must hold after every step of a game: an unprotected square never holds pieces of two
     * players, because a piece that stops on a lone opponent eats it and cannot stop on a Double Block (FR-33, FR-35).
     */
    private static void checkBoard(Game game, int seed) {
        for (Player player : game.players()) {
            for (Piece piece : player.pieces()) {
                if (!piece.isOnBoard() || piece.currentSquare().isProtected()) {
                    continue;
                }
                Square square = piece.currentSquare();
                for (Player owner : game.players()) {
                    boolean shared = owner != player && owner.pieces().stream()
                            .anyMatch(p -> p.isOnBoard() && p.currentSquare() == square);
                    assertFalse(shared, "game " + seed + ": two players on the unprotected square " + square);
                }
            }
        }
    }
}
