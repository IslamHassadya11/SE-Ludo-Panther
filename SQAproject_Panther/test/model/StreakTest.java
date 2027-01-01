package model;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the streak of right answers: every right answer in a row adds one for that player, a wrong answer starts the
 * count again, and every player has a count of their own.
 */
class StreakTest {

    private static Game game() {
        Board board = Board.build(Game.Level.MEDIUM, new SplittableRandom(42));
        List<Player.Setup> setups = new ArrayList<>();
        for (Board.Seat seat : Board.Seat.forPlayers(2)) {
            setups.add(new Player.Setup("P " + seat.ordinal(), GameFixtures.colorFor(seat)));
        }
        SplittableRandom rng = new SplittableRandom(3);
        return Game.testGame(Game.Level.MEDIUM, board, setups, Dice.forLevel(Game.Level.MEDIUM, rng),
                new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES),
                level -> new Question(1, "Which MVC part holds the rules?", List.of("Model", "View", "Controller", "Router"),
                        0, "The Model.", level, Question.Topic.MVC), () -> Surprise.BACK_THREE,
                GameFixtures.FIRST_IN_ORDER, Clock.systemUTC());
    }

    /**
     * Right answers in a row count up for the player who gives them, a wrong one starts that player again from
     * nothing, and the other player's count stays as it is.
     */
    @Test
    void rightAnswersInARowCountUp() {
        Game game = game();
        Map<Player, Integer> expected = new HashMap<>();
        List<String> seen = new ArrayList<>();
        List<String> wanted = new ArrayList<>();
        int most = 0;
        for (int choice : new int[]{0, 0, 0, 0, 0, 1, 1, 0, 0, 0}) {
            Player who = game.currentPlayer();
            Player other = game.players().get(game.players().indexOf(who) == 0 ? 1 : 0);
            int otherBefore = game.streak(other);
            game.testControls().placePiece(who.pieces().get(0), 20);
            game.testControls().askQuestion(Game.Level.EASY);
            game.answer(choice);
            expected.put(who, choice == 0 ? expected.getOrDefault(who, 0) + 1 : 0);
            most = Math.max(most, game.streak(who));
            seen.add(who.name() + " " + game.streak(who) + " other " + game.streak(other));
            wanted.add(who.name() + " " + expected.get(who) + " other " + otherBefore);
            game.continueAfterAnswer();
        }
        int longest = most;
        assertAll(
                () -> assertEquals(wanted, seen),
                () -> assertTrue(longest >= 2, "a streak of two or more was reached: " + seen),
                () -> assertEquals(0, game().streak(game().players().get(0)), "a new match starts without a streak"));
    }
}
