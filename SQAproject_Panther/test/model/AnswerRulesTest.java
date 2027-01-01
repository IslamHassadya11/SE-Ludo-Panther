package model;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of questions and answers in a match (FR-42–45): every difficulty moves 1, 2 or 3 squares forward or back,
 * wrong answers never go past the own start square, answers outside 1–4 and answers in the wrong order are refused,
 * and the deck asks every question of a difficulty before repeating one.
 */
class AnswerRulesTest {

    private static final List<String> ANSWERS = List.of("Model", "View", "Controller", "Router");

    /**
     * A test game whose questions all have the given difficulty, with the right answer first.
     */
    private static Game game() {
        Board board = Board.build(Game.Level.MEDIUM, new SplittableRandom(42));
        List<Player.Setup> setups = new ArrayList<>();
        for (Board.Seat seat : Board.Seat.forPlayers(2)) {
            setups.add(new Player.Setup("P " + seat.ordinal(), GameFixtures.colorFor(seat)));
        }
        SplittableRandom rng = new SplittableRandom(3);
        return Game.testGame(Game.Level.MEDIUM, board, setups, Dice.forLevel(Game.Level.MEDIUM, rng),
                new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES),
                level -> new Question(1, "Which MVC part holds the rules?", ANSWERS, 0, "The Model.", level,
                        Question.Topic.MVC), () -> Surprise.BACK_THREE, GameFixtures.FIRST_IN_ORDER, Clock.systemUTC());
    }

    /**
     * A square index with only regular squares from {@code back} before it to {@code ahead} after it.
     */
    private static int quiet(Piece piece, int back, int ahead) {
        for (int i = Math.max(back, 8); i < piece.path().size() - ahead - 8; i++) {
            boolean ok = true;
            for (int k = i - back; k <= i + ahead; k++) {
                ok &= piece.path().get(k).type() == Square.Type.REGULAR;
            }
            if (ok) {
                return i;
            }
        }
        throw new IllegalStateException("no quiet stretch");
    }

    /**
     * Right answers move 1, 2 and 3 squares forward for easy, medium and hard questions; wrong ones 1, 2 and 3 back.
     */
    @Test
    void everyDifficultyMovesItsSteps() {
        for (Game.Level level : Game.Level.values()) {
            for (boolean right : new boolean[]{true, false}) {
                Game game = game();
                Piece piece = game.currentPlayer().pieces().get(0);
                int start = quiet(piece, 3, 3);
                game.testControls().placePiece(piece, start);
                game.testControls().askQuestion(level);
                game.answer(right ? 0 : 3);
                game.continueAfterAnswer();
                int steps = level.ordinal() + 1;
                assertEquals(start + (right ? steps : -steps), piece.progress(), level + " " + right);
            }
        }
    }

    /**
     * Going back for a wrong answer stops at the own start square, never in the castle (FR-37).
     */
    @Test
    void wrongAnswerStopsAtTheStartSquare() {
        Game game = game();
        Piece piece = game.currentPlayer().pieces().get(0);
        game.testControls().placePiece(piece, 1);
        game.testControls().askQuestion(Game.Level.HARD);
        game.answer(2);
        game.continueAfterAnswer();
        assertEquals(0, piece.progress());
        assertFalse(piece.isInCastle());
    }

    /**
     * Going back onto a lone opponent captures it.
     */
    @Test
    void goingBackCapturesALoneOpponent() {
        Game game = game();
        Piece piece = game.currentPlayer().pieces().get(0);
        Player other = game.players().get(1);
        int start = quiet(piece, 3, 0);
        game.testControls().placePiece(piece, start);
        Square behind = piece.path().get(start - 3);
        Piece victim = other.pieces().get(0);
        GameFixtures.place(victim, behind);
        game.testControls().askQuestion(Game.Level.HARD);
        game.answer(1);
        game.continueAfterAnswer();
        assertEquals(start - 3, piece.progress());
        assertTrue(victim.isInCastle(), "a lone opponent is captured going back too");
    }

    /**
     * Going back into an opponent Double Block stops before it.
     */
    @Test
    void goingBackStopsBeforeADoubleBlock() {
        Game blocked = game();
        Piece mover = blocked.currentPlayer().pieces().get(0);
        Player opponent = blocked.players().get(1);
        int from = quiet(mover, 3, 0);
        blocked.testControls().placePiece(mover, from);
        Square block = mover.path().get(from - 2);
        GameFixtures.place(opponent.pieces().get(0), block);
        GameFixtures.place(opponent.pieces().get(1), block);
        blocked.testControls().askQuestion(Game.Level.HARD);
        blocked.answer(1);
        blocked.continueAfterAnswer();
        assertEquals(from - 1, mover.progress(), "it stops right before the Double Block");
    }

    /**
     * Answers outside 1–4, a second answer and Continue before an answer are refused.
     */
    @Test
    void answersInTheWrongWayAreRefused() {
        Game game = game();
        Piece piece = game.currentPlayer().pieces().get(0);
        game.testControls().placePiece(piece, quiet(piece, 3, 3));
        game.testControls().askQuestion(Game.Level.EASY);
        assertThrows(IllegalStateException.class, game::continueAfterAnswer, "Continue before an answer");
        assertThrows(IllegalArgumentException.class, () -> game.answer(-1));
        assertThrows(IllegalArgumentException.class, () -> game.answer(4));
        game.answer(0);
        assertThrows(IllegalStateException.class, () -> game.answer(1), "a second answer");
        assertThrows(IllegalStateException.class, game::roll, "no roll while the answer is shown");
    }

    /**
     * The deck asks every question of a difficulty once before any repeats, and never mixes difficulties.
     */
    @Test
    void deckAsksEveryQuestionBeforeRepeating() {
        List<Question> bank = QuestionBank.DefaultQuestions.all();
        Question.Deck deck = new Question.Deck(bank, new SplittableRandom(9));
        for (Game.Level level : Game.Level.values()) {
            long count = bank.stream().filter(q -> q.level() == level).count();
            Set<Integer> seen = new HashSet<>();
            for (int i = 0; i < count; i++) {
                Question q = deck.next(level);
                assertEquals(level, q.level());
                assertTrue(seen.add(q.id()), "no repeat before all " + count + " were asked");
            }
            assertTrue(seen.contains(deck.next(level).id()), "then the pile starts again");
        }
    }

    /**
     * Answers are counted in the statistics, right and wrong.
     */
    @Test
    void answersAreCounted() {
        Game game = game();
        Player player = game.currentPlayer();
        Piece piece = player.pieces().get(0);
        game.testControls().placePiece(piece, quiet(piece, 3, 3));
        game.testControls().askQuestion(Game.Level.EASY);
        game.answer(2);
        assertEquals(1, game.stats().questionsWrong(player));
        assertEquals(0, game.stats().questionsRight(player));
    }
}
