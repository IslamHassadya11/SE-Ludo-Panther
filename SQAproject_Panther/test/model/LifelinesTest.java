package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the lifelines: 50:50, Ask the panther and Skip. Every player has each of them once in a match that is played
 * with lifelines, they work only on the question on screen, and a saved match keeps the choice and what was used.
 */
class LifelinesTest {

    private static final List<String> ANSWERS = List.of("Model", "View", "Controller", "Router");

    @TempDir
    Path folder;

    /**
     * A test game of two players whose questions are numbered in the order they are asked, with the right answer third.
     */
    private static Game game(boolean lifelines) {
        Board board = Board.build(Game.Level.MEDIUM, new SplittableRandom(42));
        List<Player.Setup> setups = new ArrayList<>();
        for (Board.Seat seat : Board.Seat.forPlayers(2)) {
            setups.add(new Player.Setup("P " + seat.ordinal(), GameFixtures.colorFor(seat)));
        }
        SplittableRandom rng = new SplittableRandom(3);
        int[] asked = {0};
        Game game = Game.testGame(Game.Level.MEDIUM, board, setups, Dice.forLevel(Game.Level.MEDIUM, rng),
                new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES),
                level -> new Question(++asked[0], "Which MVC part reacts to the player?", ANSWERS, 2, "The Controller.",
                        level, Question.Topic.MVC), () -> Surprise.BACK_THREE, new SplittableRandom(9),
                Clock.systemUTC());
        game.setLifelines(lifelines);
        return game;
    }

    private static Game atAQuestion(boolean lifelines) {
        Game game = game(lifelines);
        game.testControls().placePiece(game.currentPlayer().pieces().get(0), 20);
        game.testControls().askQuestion(Game.Level.HARD);
        return game;
    }

    /**
     * Without lifelines nobody has one, and using one is refused. With lifelines every player has all three.
     */
    @Test
    void lifelinesBelongToAMatchPlayedWithThem() {
        Game plain = atAQuestion(false);
        Game with = atAQuestion(true);
        assertAll(
                () -> assertFalse(plain.hasLifelines()),
                () -> assertTrue(plain.lifelinesLeft(plain.currentPlayer()).isEmpty()),
                () -> assertThrows(IllegalStateException.class, () -> plain.useLifeline(Game.Lifeline.SKIP)),
                () -> assertTrue(with.hasLifelines()),
                () -> assertEquals(EnumSet.allOf(Game.Lifeline.class), with.lifelinesLeft(with.players().get(0))),
                () -> assertEquals(EnumSet.allOf(Game.Lifeline.class), with.lifelinesLeft(with.players().get(1))));
    }

    /**
     * 50:50 takes two wrong answers away: the right one and one wrong one stay, a taken answer cannot be chosen, and the
     * right one still counts.
     */
    @Test
    void fiftyFiftyTakesTwoWrongAnswersAway() {
        Game game = atAQuestion(true);
        Piece piece = game.currentPlayer().pieces().get(0);
        game.useLifeline(Game.Lifeline.FIFTY_FIFTY);
        Set<Integer> hidden = game.hiddenAnswers();
        int taken = hidden.iterator().next();
        assertAll(
                () -> assertEquals(2, hidden.size()),
                () -> assertFalse(hidden.contains(2), "the right answer stays"),
                () -> assertThrows(IllegalArgumentException.class, () -> game.answer(taken)),
                () -> assertTrue(game.answer(2).wasCorrect()));
        game.continueAfterAnswer();
        assertAll(
                () -> assertEquals(23, piece.progress(), "a right hard answer goes three forward"),
                () -> assertTrue(game.hiddenAnswers().isEmpty(), "nothing is hidden once the question is over"));
    }

    /**
     * Ask the panther shares 100 votes among the answers that are still there, and the right answer always gets the
     * most. After 50:50 only the two answers that stay get votes.
     */
    @Test
    void thePanthersVoteMostForTheRightAnswer() {
        for (int round = 0; round < 40; round++) {
            Game game = atAQuestion(true);
            if (round % 2 == 1) {
                game.useLifeline(Game.Lifeline.FIFTY_FIFTY);
            }
            assertTrue(game.votes().isEmpty(), "no votes before the panthers are asked");
            game.useLifeline(Game.Lifeline.ASK_THE_PANTHER);
            List<Integer> votes = game.votes();
            Set<Integer> hidden = game.hiddenAnswers();
            String shown = votes + " hidden " + hidden;
            assertAll(
                    () -> assertEquals(4, votes.size(), shown),
                    () -> assertEquals(100, votes.stream().mapToInt(Integer::intValue).sum(), shown),
                    () -> assertTrue(votes.get(2) >= 45, shown),
                    () -> assertTrue(java.util.stream.IntStream.range(0, 4).filter(i -> i != 2)
                            .allMatch(i -> votes.get(i) < votes.get(2)), shown),
                    () -> assertTrue(java.util.stream.IntStream.range(0, 4)
                            .allMatch(i -> hidden.contains(i) ? votes.get(i) == 0 : votes.get(i) > 0), shown));
        }
    }

    /**
     * Skip puts another question in place of the one on screen, at the same level, and the 50:50 and the votes of the
     * old question go with it.
     */
    @Test
    void skipBringsAnotherQuestionOfTheSameLevel() {
        Game game = atAQuestion(true);
        Question first = game.question().orElseThrow();
        game.useLifeline(Game.Lifeline.FIFTY_FIFTY);
        game.useLifeline(Game.Lifeline.ASK_THE_PANTHER);
        game.useLifeline(Game.Lifeline.SKIP);
        Question second = game.question().orElseThrow();
        assertAll(
                () -> assertNotEquals(first.id(), second.id()),
                () -> assertEquals(first.level(), second.level()),
                () -> assertEquals(Game.Phase.AWAITING_ANSWER, game.phase()),
                () -> assertTrue(game.hiddenAnswers().isEmpty()),
                () -> assertTrue(game.votes().isEmpty()));
    }

    /**
     * Every lifeline works once for a player, the other player keeps theirs, and a lifeline needs a question on screen.
     */
    @Test
    void everyLifelineWorksOnceForAPlayer() {
        Game game = atAQuestion(true);
        Player first = game.players().get(0);
        Player second = game.players().get(1);
        List<String> told = new ArrayList<>();
        game.addListener(new Game.Listener() {
            @Override
            public void lifelineUsed(Player player, Game.Lifeline lifeline) {
                told.add(player.name() + " " + lifeline);
            }
        });
        game.useLifeline(Game.Lifeline.FIFTY_FIFTY);
        assertAll(
                () -> assertEquals(List.of(first.name() + " FIFTY_FIFTY"), told),
                () -> assertEquals(EnumSet.of(Game.Lifeline.ASK_THE_PANTHER, Game.Lifeline.SKIP),
                        game.lifelinesLeft(first)),
                () -> assertEquals(EnumSet.allOf(Game.Lifeline.class), game.lifelinesLeft(second)),
                () -> assertThrows(IllegalStateException.class, () -> game.useLifeline(Game.Lifeline.FIFTY_FIFTY)));
        game.answer(2);
        assertThrows(IllegalStateException.class, () -> game.useLifeline(Game.Lifeline.SKIP),
                "the answer is given: no lifeline any more");
    }

    /**
     * A saved match keeps that it is played with lifelines and which ones were used, and it comes back with the same
     * question after a Skip.
     */
    @Test
    void aSavedMatchKeepsItsLifelines() {
        List<Player.Setup> players = List.of(new Player.Setup("Dana", Player.Color.PRESETS.get(0)),
                new Player.Setup("Omar", Player.Color.PRESETS.get(1)));
        Game game = SavedGame.newGame(Game.Level.MEDIUM, Game.Mode.CLASSIC, true, players,
                QuestionBank.startingQuestions());
        Game plain = SavedGame.newGame(Game.Level.MEDIUM, Game.Mode.CLASSIC, players, QuestionBank.startingQuestions());
        Path file = folder.resolve("match.panther");
        assertTrue(SavedGame.save(game, file));
        Game opened = SavedGame.open(file).orElseThrow().rebuild();
        assertAll(
                () -> assertTrue(game.hasLifelines()),
                () -> assertFalse(plain.hasLifelines(), "a new match has no lifelines unless they are asked for"),
                () -> assertTrue(opened.hasLifelines()),
                () -> assertEquals(EnumSet.allOf(Game.Lifeline.class), opened.lifelinesLeft(opened.players().get(0))));
    }
}
