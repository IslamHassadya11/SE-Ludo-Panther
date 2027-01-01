package model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Observer pattern (NFR-21): the match statistics are an observer of the game. The game only announces
 * what happened; the statistics count it, and they hear every event before the screens do.
 */
class StatisticsListenerTest {

    /**
     * The statistics of a game are one of its observers.
     */
    @Test
    void statisticsAreAnObserverOfTheGame() {
        Game game = GameFixtures.game(new ScriptedDice(), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        assertInstanceOf(Game.Listener.class, game.stats());
    }

    /**
     * Statistics fed with events directly count exactly what they hear, without any game.
     */
    @Test
    void statisticsCountWhatTheyHear() {
        Game game = GameFixtures.game(new ScriptedDice(), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        Player green = game.players().get(0);
        Player other = game.players().get(1);
        GameStats stats = new GameStats(game.players());
        stats.diceRolled(green, Dice.Roll.stepOnly(6));
        stats.diceRolled(green, Dice.Roll.stepOnly(5));
        Piece mover = green.pieces().get(0);
        Piece victim = other.pieces().get(0);
        stats.pieceMoved(new Move.Result(new Move(mover, Move.Kind.FULL, 4, 9), List.of(victim), false, false));
        stats.pieceMoved(new Move.Result(new Move(mover, Move.Kind.RELEASE, Piece.IN_CASTLE, 0), List.of(), false, false));
        stats.pieceMoved(new Move.Result(new Move(mover, Move.Kind.SURPRISE_BACK, 9, 6), List.of(), false, false));
        Question q = new Question(1, "Which MVC part holds the rules?", List.of("Model", "View", "Controller", "Router"),
                0, "The Model.", Game.Level.EASY, Question.Topic.MVC);
        stats.questionAnswered(new Game.Answer(green, q, 0, true));
        stats.questionAnswered(new Game.Answer(green, q, 2, false));
        stats.questionAnswered(new Game.Answer(green, q, 1, false));
        stats.surpriseDrawn(new Game.SurpriseEvent(green, mover, Surprise.BACK_THREE, List.of(), true));
        assertAll(
                () -> assertEquals(1, stats.sixes(green)),
                () -> assertEquals(5, stats.squaresWalked(green), "only the normal move counts: 4 → 9"),
                () -> assertEquals(1, stats.captures(green)),
                () -> assertEquals(1, stats.timesCaptured(other)),
                () -> assertEquals(1, stats.captures(green, other)),
                () -> assertEquals(1, stats.questionsRight(green)),
                () -> assertEquals(2, stats.questionsWrong(green)),
                () -> assertEquals(1, stats.surprises(green)),
                () -> assertEquals(0, stats.captures(other)));
    }

    /**
     * A right answer that moves a panther forward is walking; a wrong answer that moves it back is not.
     */
    @Test
    void answerMovesCountOnlyForward() {
        Game game = GameFixtures.game(new ScriptedDice(), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        Player green = game.players().get(0);
        Piece piece = green.pieces().get(0);
        GameStats stats = new GameStats(game.players());
        stats.pieceMoved(new Move.Result(new Move(piece, Move.Kind.QUESTION_FORWARD, 10, 13), List.of(), false, false));
        stats.pieceMoved(new Move.Result(new Move(piece, Move.Kind.QUESTION_BACK, 13, 10), List.of(), false, false));
        assertEquals(3, stats.squaresWalked(green));
    }

    /**
     * When a screen hears about a capture, the statistics already counted it: they are the first observer.
     */
    @Test
    void statisticsHearBeforeTheScreens() {
        Game game = GameFixtures.game(new ScriptedDice().steps(3), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        Player green = game.currentPlayer();
        Piece mover = green.pieces().get(0);
        Piece victim = GameFixtures.player(game, Board.Seat.BOTTOM_RIGHT).pieces().get(0);
        int landing = GameFixtures.regularIndexFrom(mover, 20);
        mover.setProgress(landing - 3);
        GameFixtures.place(victim, mover.path().get(landing));
        List<Integer> seenByScreen = new ArrayList<>();
        game.addListener(new Game.Listener() {
            @Override
            public void pieceMoved(Move.Result result) {
                seenByScreen.add(game.stats().captures(green));
            }
        });
        game.roll();
        game.move(mover);
        assertEquals(List.of(1), seenByScreen);
    }

    /**
     * Removing a screen's observer does not stop the counting.
     */
    @Test
    void removingAScreenKeepsTheCounting() {
        Game game = GameFixtures.game(new ScriptedDice().steps(6), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        Game.Listener screen = new Game.Listener() {
        };
        game.addListener(screen);
        game.removeListener(screen);
        Player green = game.currentPlayer();
        game.roll();
        assertEquals(1, game.stats().sixes(green));
    }

    /**
     * Someone who is not in the match has no counts.
     */
    @Test
    void strangerHasNoCounts() {
        Game game = GameFixtures.game(new ScriptedDice(), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        Game other = GameFixtures.game(new ScriptedDice(), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        Player stranger = other.players().get(0);
        assertEquals(0, game.stats().captures(stranger));
        assertEquals(0, game.stats().squaresWalked(stranger));
        assertEquals(0, game.stats().captures(stranger, game.players().get(0)));
    }
}
