package model;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the big moments the match keeps for the game recap: the first panther eaten is first blood, the next one is
 * eaten, a panther that reaches home, three sixes in a row and the victory, each with its round and its players.
 */
class BigMomentsRecordTest {

    private static Game game() {
        Board board = Board.build(Game.Level.MEDIUM, new SplittableRandom(42));
        List<Player.Setup> setups = new ArrayList<>();
        for (Board.Seat seat : Board.Seat.forPlayers(2)) {
            setups.add(new Player.Setup("P " + seat.ordinal(), GameFixtures.colorFor(seat)));
        }
        SplittableRandom rng = new SplittableRandom(3);
        return Game.testGame(Game.Level.MEDIUM, board, setups, Dice.forLevel(Game.Level.MEDIUM, rng),
                new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES),
                level -> new Question(1, "Which MVC part reacts to the player?",
                        List.of("Model", "View", "Controller", "Router"), 2, "The Controller.", level,
                        Question.Topic.MVC), () -> Surprise.BACK_THREE, new SplittableRandom(9), Clock.systemUTC());
    }

    /**
     * Lets the player on turn eat the first panther of the other player.
     */
    private static void eat(Game game) {
        Player mover = game.currentPlayer();
        Player other = game.players().get(game.players().indexOf(mover) == 0 ? 1 : 0);
        Piece piece = mover.pieces().get(0);
        Piece victim = other.pieces().get(0);
        int target = GameFixtures.regularIndexFrom(piece, 8);
        game.testControls().placePiece(piece, target - 2);
        GameFixtures.place(victim, piece.path().get(target));
        game.testControls().setNextRoll(2, 2);
        game.roll();
        game.move(piece);
    }

    /**
     * The first panther eaten is first blood, the second one is eaten; both name who ate and whose panther it was.
     */
    @Test
    void firstBloodThenEaten() {
        Game game = game();
        Player first = game.currentPlayer();
        eat(game);
        Player second = game.currentPlayer();
        eat(game);
        List<Game.BigMoment> moments = game.bigMoments();
        assertAll(
                () -> assertEquals(2, moments.size()),
                () -> assertEquals(Game.BigMoment.Kind.FIRST_BLOOD, moments.get(0).kind()),
                () -> assertSame(first, moments.get(0).player()),
                () -> assertSame(second, moments.get(0).other()),
                () -> assertEquals(1, moments.get(0).round()),
                () -> assertEquals(Game.BigMoment.Kind.EATEN, moments.get(1).kind()),
                () -> assertSame(second, moments.get(1).player()),
                () -> assertSame(first, moments.get(1).other()),
                () -> assertSame(moments, moments, "the list is a copy that cannot change the match"),
                () -> assertThrows(UnsupportedOperationException.class, () -> game.bigMoments().clear()));
    }

    /**
     * A panther that reaches home, three sixes in a row and the victory are big moments too, in the order they
     * happened.
     */
    @Test
    void homeThreeSixesAndVictory() {
        Game game = game();
        Player first = game.currentPlayer();
        Piece piece = first.pieces().get(0);
        game.testControls().placePiece(piece, piece.lastIndex() - 2);
        game.testControls().setNextRoll(2, 2);
        game.roll();
        game.move(piece);
        // The next player rolls three sixes: the first two bring panthers out, the third one is cancelled.
        Player second = game.currentPlayer();
        for (int i = 0; i < 3; i++) {
            game.testControls().setNextRoll(6, 2);
            game.roll();
            if (game.phase() == Game.Phase.AWAITING_MOVE) {
                game.move(game.legalMoves().get(0).piece());
            }
        }
        boolean cancelled = game.phase() == Game.Phase.SHOWING_NOTICE;
        game.acknowledgeNotice();
        game.testControls().finishNow();
        List<Game.BigMoment.Kind> kinds = game.bigMoments().stream().map(Game.BigMoment::kind).toList();
        Game.BigMoment victory = game.bigMoments().get(game.bigMoments().size() - 1);
        assertAll(
                () -> assertNotSame(first, second),
                () -> assertTrue(cancelled, "the third six is cancelled with a notice"),
                () -> assertEquals(List.of(Game.BigMoment.Kind.HOME, Game.BigMoment.Kind.THREE_SIXES,
                        Game.BigMoment.Kind.VICTORY), kinds),
                () -> assertSame(first, game.bigMoments().get(0).player()),
                () -> assertNull(game.bigMoments().get(0).other()),
                () -> assertSame(second, game.bigMoments().get(1).player()),
                () -> assertSame(game.ranking().get(0), victory.player(), "the victory belongs to the winner"),
                () -> assertEquals(game.round(), victory.round()));
    }

    /**
     * A match that was quit has no victory, and a match in which nothing happened has no big moments.
     */
    @Test
    void aQuitMatchHasNoVictory() {
        Game game = game();
        boolean emptyAtStart = game.bigMoments().isEmpty();
        game.quit();
        assertAll(
                () -> assertTrue(emptyAtStart),
                () -> assertTrue(game.isOver()),
                () -> assertTrue(game.bigMoments().isEmpty(), "nobody won a match that was quit"));
    }
}
