package model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the awards of the comic awards page (US-05, FR-55): who wins each award, ties, and awards nobody earned.
 */
class AwardsTest {

    private static final Question QUESTION = new Question(1, "Which MVC part holds the rules?",
            List.of("Model", "View", "Controller", "Router"), 0, "The Model.", Game.Level.EASY, Question.Topic.MVC);

    /**
     * Statistics of a game with this many players, filled by events.
     */
    private record Match(List<Player> players, GameStats stats) {

        /**
         * @param count 2, 3 or 4 players
         */
        static Match of(int count) {
            Board.Seat[] seats = Board.Seat.forPlayers(count).toArray(new Board.Seat[0]);
            Game game = GameFixtures.game(new ScriptedDice(), seats);
            return new Match(game.players(), new GameStats(game.players()));
        }

        void capture(int eater, int victim) {
            Piece mover = players.get(eater).pieces().get(0);
            Piece eaten = players.get(victim).pieces().get(0);
            stats.pieceMoved(new Move.Result(new Move(mover, Move.Kind.FULL, 1, 1), List.of(eaten), false, false));
        }

        void walk(int player, int squares) {
            Piece mover = players.get(player).pieces().get(0);
            stats.pieceMoved(new Move.Result(new Move(mover, Move.Kind.FULL, 0, squares), List.of(), false, false));
        }

        void answer(int player, boolean right) {
            stats.questionAnswered(new Game.Answer(players.get(player), QUESTION, right ? 0 : 1, right));
        }

        Awards.Award award(Awards.Kind kind) {
            return Awards.of(stats, players).stream().filter(a -> a.kind() == kind).findFirst().orElse(null);
        }
    }

    /**
     * Each award goes to the player with the highest value.
     */
    @Test
    void eachAwardGoesToTheBestPlayer() {
        Match m = Match.of(3);
        m.capture(0, 1);
        m.capture(0, 1);
        m.capture(2, 1);
        m.walk(2, 40);
        m.walk(0, 12);
        m.answer(1, true);
        m.answer(1, true);
        m.answer(1, false);
        m.answer(0, true);
        assertAll(
                () -> assertEquals(List.of(m.players().get(0)), m.award(Awards.Kind.MOST_RUTHLESS).winners()),
                () -> assertEquals(2, m.award(Awards.Kind.MOST_RUTHLESS).value()),
                () -> assertEquals(List.of(m.players().get(1)), m.award(Awards.Kind.UNLUCKIEST).winners()),
                () -> assertEquals(3, m.award(Awards.Kind.UNLUCKIEST).value()),
                () -> assertEquals(List.of(m.players().get(2)), m.award(Awards.Kind.MARATHON).winners()),
                () -> assertEquals(40, m.award(Awards.Kind.MARATHON).value()));
        Awards.Award brain = m.award(Awards.Kind.BIG_BRAIN);
        assertAll(
                () -> assertEquals(List.of(m.players().get(1)), brain.winners()),
                () -> assertEquals(2, brain.value()),
                () -> assertEquals(3, brain.asked(), "2 of 3 questions right"));
    }

    /**
     * Players with the same best value share the award.
     */
    @Test
    void tiesAreShared() {
        Match m = Match.of(4);
        m.capture(0, 2);
        m.capture(3, 1);
        List<Player> winners = m.award(Awards.Kind.MOST_RUTHLESS).winners();
        assertEquals(List.of(m.players().get(0), m.players().get(3)), winners);
    }

    /**
     * An award nobody earned is left out; a game without any event has no awards at all.
     */
    @Test
    void unearnedAwardsAreLeftOut() {
        Match m = Match.of(2);
        assertTrue(Awards.of(m.stats(), m.players()).isEmpty());
        m.walk(0, 5);
        List<Awards.Award> awards = Awards.of(m.stats(), m.players());
        assertEquals(1, awards.size());
        assertEquals(Awards.Kind.MARATHON, awards.get(0).kind());
        assertNull(m.award(Awards.Kind.BIG_BRAIN), "wrong answers only earn no Big Brain");
        m.answer(1, false);
        assertNull(m.award(Awards.Kind.BIG_BRAIN));
    }

    /**
     * The awards come in a fixed order: Most Ruthless, Big Brain, Unluckiest, Marathon.
     */
    @Test
    void awardsComeInTheirOrder() {
        Match m = Match.of(2);
        m.walk(0, 3);
        m.capture(1, 0);
        m.answer(0, true);
        List<Awards.Kind> kinds = Awards.of(m.stats(), m.players()).stream().map(Awards.Award::kind).toList();
        assertEquals(List.of(Awards.Kind.MOST_RUTHLESS, Awards.Kind.BIG_BRAIN, Awards.Kind.UNLUCKIEST,
                Awards.Kind.MARATHON), kinds);
    }

    /**
     * The awards of a real game come from its own statistics.
     */
    @Test
    void awardsOfARealGame() {
        Game game = GameFixtures.game(new ScriptedDice().steps(3), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        Player green = game.currentPlayer();
        Piece mover = green.pieces().get(0);
        Piece victim = GameFixtures.player(game, Board.Seat.BOTTOM_RIGHT).pieces().get(0);
        int landing = GameFixtures.regularIndexFrom(mover, 20);
        mover.setProgress(landing - 3);
        GameFixtures.place(victim, mover.path().get(landing));
        game.roll();
        game.move(mover);
        List<Awards.Award> awards = Awards.of(game.stats(), game.players());
        assertEquals(List.of(green), awards.get(0).winners());
        assertEquals(Awards.Kind.MOST_RUTHLESS, awards.get(0).kind());
    }
}
