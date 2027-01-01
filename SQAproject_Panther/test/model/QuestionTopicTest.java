package model;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of questions of a chosen topic (NFR-30, the admin's test panel): the deck deals a question of the chosen
 * difficulty and topic without repeating it soon, says when it has none, and the test controls ask it by the normal
 * rules; when no such question exists the game stays as it was.
 */
class QuestionTopicTest {

    private static final List<String> ANSWERS = List.of("Model", "View", "Controller", "Router");

    /**
     * A question of a difficulty and topic.
     */
    private static Question question(int id, Game.Level level, Question.Topic topic) {
        return new Question(id, "Question number " + id + " of the test?", ANSWERS, 0, "Because.", level, topic,
                List.of("", "Not this.", "Not that.", "No."));
    }

    /**
     * A Medium test game whose questions come from the given deck.
     */
    private static Game testGame(Question.Source questions) {
        Board board = Board.build(Game.Level.MEDIUM, new SplittableRandom(42));
        List<Player.Setup> setups = new ArrayList<>();
        for (Board.Seat seat : Board.Seat.forPlayers(2)) {
            setups.add(new Player.Setup("P " + seat.ordinal(), GameFixtures.colorFor(seat)));
        }
        SplittableRandom rng = new SplittableRandom(7);
        return Game.testGame(Game.Level.MEDIUM, board, setups, Dice.forLevel(Game.Level.MEDIUM, rng),
                new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES), questions, () -> Surprise.BACK_THREE,
                GameFixtures.FIRST_IN_ORDER, Clock.systemUTC());
    }

    /**
     * The game's own questions have every topic in every difficulty, and the deck deals the one asked for.
     */
    @Test
    void deckDealsEveryDifficultyAndTopic() {
        Question.Deck deck = new Question.Deck(QuestionBank.DefaultQuestions.all(), new SplittableRandom(3));
        for (Game.Level level : Game.Level.values()) {
            for (Question.Topic topic : Question.Topic.values()) {
                assertTrue(deck.has(level, topic), level + " " + topic);
                Question q = deck.next(level, topic);
                assertEquals(level, q.level());
                assertEquals(topic, q.topic());
            }
        }
    }

    /**
     * The questions of one topic are dealt without repeats until all of them were asked.
     */
    @Test
    void topicQuestionsAreNotRepeatedSoon() {
        List<Question> bank = List.of(question(1, Game.Level.HARD, Question.Topic.MVC),
                question(2, Game.Level.HARD, Question.Topic.MVC), question(3, Game.Level.HARD, Question.Topic.MVC),
                question(4, Game.Level.HARD, Question.Topic.AGILE));
        Question.Deck deck = new Question.Deck(bank, new SplittableRandom(5));
        deck.next(Game.Level.HARD);
        Set<Integer> seen = new HashSet<>();
        // The pile was shuffled by the first question; the MVC ones still in it come first, without repeats.
        for (int i = 0; i < 2; i++) {
            assertTrue(seen.add(deck.next(Game.Level.HARD, Question.Topic.MVC).id()));
        }
        assertEquals(Question.Topic.MVC, deck.next(Game.Level.HARD, Question.Topic.MVC).topic(),
                "once the pile has none left, one is picked again");
    }

    /**
     * Any topic ({@code null}) is the normal deal of the difficulty.
     */
    @Test
    void anyTopicIsTheNormalDeal() {
        List<Question> bank = List.of(question(1, Game.Level.EASY, Question.Topic.MVC));
        Question.Deck deck = new Question.Deck(bank, new SplittableRandom(5));
        assertEquals(1, deck.next(Game.Level.EASY, null).id());
        assertTrue(deck.has(Game.Level.EASY, null));
        assertFalse(deck.has(Game.Level.MEDIUM, null));
    }

    /**
     * A difficulty without a question of the topic is refused with a clear exception.
     */
    @Test
    void missingTopicIsRefused() {
        Question.Deck deck = new Question.Deck(List.of(question(1, Game.Level.EASY, Question.Topic.MVC)),
                new SplittableRandom(5));
        assertFalse(deck.has(Game.Level.EASY, Question.Topic.AGILE));
        assertThrows(NoSuchElementException.class, () -> deck.next(Game.Level.EASY, Question.Topic.AGILE));
    }

    /**
     * A fixed source (as in tests) gives its question only when the topic fits.
     */
    @Test
    void fixedSourceChecksTheTopic() {
        Question mvc = question(9, Game.Level.EASY, Question.Topic.MVC);
        Question.Source source = level -> mvc;
        assertSame(mvc, source.next(Game.Level.EASY, Question.Topic.MVC));
        assertSame(mvc, source.next(Game.Level.EASY, null));
        assertThrows(NoSuchElementException.class, () -> source.next(Game.Level.EASY, Question.Topic.AGILE));
    }

    /**
     * The test controls ask a question of the chosen difficulty and topic, which plays by the normal rules.
     */
    @Test
    void testControlsAskTheChosenTopic() {
        Game game = testGame(new Question.Deck(QuestionBank.DefaultQuestions.all(), new SplittableRandom(1)));
        Piece piece = game.currentPlayer().pieces().get(0);
        game.testControls().placePiece(piece, 10);
        game.testControls().askQuestion(Game.Level.HARD, Question.Topic.DESIGN_PATTERNS);
        assertEquals(Game.Phase.AWAITING_ANSWER, game.phase());
        Question asked = game.question().orElseThrow();
        assertEquals(Game.Level.HARD, asked.level());
        assertEquals(Question.Topic.DESIGN_PATTERNS, asked.topic());
    }

    /**
     * When there is no question of that topic, nothing changes: the game still waits for a roll.
     */
    @Test
    void missingTopicLeavesTheGameAsItWas() {
        Game game = testGame(new Question.Deck(List.of(question(1, Game.Level.MEDIUM, Question.Topic.MVC)),
                new SplittableRandom(1)));
        Piece piece = game.currentPlayer().pieces().get(0);
        game.testControls().placePiece(piece, 10);
        assertEquals(Game.TestControls.Outcome.NO_SUCH_QUESTION,
                game.testControls().askQuestion(Game.Level.MEDIUM, Question.Topic.AGILE));
        assertEquals(Game.Phase.AWAITING_ROLL, game.phase());
        assertTrue(game.question().isEmpty());
        game.testControls().askQuestion(Game.Level.MEDIUM, Question.Topic.MVC);
        assertEquals(Game.Phase.AWAITING_ANSWER, game.phase());
    }

    /**
     * Every surprise can be shown on purpose from the test controls.
     */
    @Test
    void everySurpriseCanBeShown() {
        for (Surprise kind : Surprise.values()) {
            Game game = testGame(level -> question(1, level, Question.Topic.MVC));
            List<Piece> pieces = game.currentPlayer().pieces();
            game.testControls().placePiece(pieces.get(0), 12);
            game.testControls().placePiece(game.players().get(1).pieces().get(0), 20);
            game.testControls().drawSurprise(kind);
            assertEquals(Game.Phase.SHOWING_SURPRISE, game.phase(), kind.name());
            assertEquals(kind, game.surprise().orElseThrow().surprise());
        }
    }

    /**
     * After the extra-roll surprise, the chosen roll may use the UltraBoost die (1–6) instead of Boost (1–3).
     */
    @Test
    void extraRollTakesUltraBoostValues() {
        Game game = testGame(level -> question(1, level, Question.Topic.MVC));
        game.testControls().placePiece(game.currentPlayer().pieces().get(0), 12);
        assertEquals(Game.TestControls.Outcome.DOES_NOT_FIT, game.testControls().setNextRoll(2, 6));
        game.testControls().drawSurprise(Surprise.EXTRA_ROLL);
        game.acknowledgeSurprise();
        assertTrue(game.nextRollIsBonus());
        game.testControls().setNextRoll(2, 6);
        assertEquals(new Dice.Roll(2, 6), game.roll());
    }
}
