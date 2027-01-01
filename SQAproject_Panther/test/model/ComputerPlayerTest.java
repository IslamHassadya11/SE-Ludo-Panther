package model;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the computer opponents (Strategy pattern): every skill only plays what the rules allow, answers questions as
 * well as it should, and a better skill really wins more games.
 */
class ComputerPlayerTest {

    private static final Question QUESTION = new Question(1, "Which answer is the right one?",
            List.of("first", "second", "third", "fourth"), 2, "The third one.", Game.Level.EASY, Question.Topic.AGILE);

    /**
     * A match of two computer opponents.
     */
    private static Game match(Game.Level level, long seed, ComputerPlayer.Skill first, ComputerPlayer.Skill second) {
        SplittableRandom rng = new SplittableRandom(seed);
        List<Player.Setup> setups = List.of(new Player.Setup("One", Player.Color.PRESETS.get(0), first),
                new Player.Setup("Two", Player.Color.PRESETS.get(2), second));
        return new Game(level, Board.build(level, Board.Seat.forPlayers(2), rng), setups, Dice.forLevel(level, rng),
                new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES), l -> QUESTION, () -> Surprise.draw(rng), rng,
                Clock.systemUTC());
    }

    /**
     * Plays a match of computer opponents to its end and checks that every choice is one the rules offer.
     *
     * @return the winner
     */
    private static Player play(Game game, SplittableRandom rng) {
        int steps = 0;
        while (!game.isOver()) {
            assertTrue(++steps < 100_000, "the match ends");
            ComputerPlayer computer = game.playerToAct().computer().orElseThrow().strategy();
            switch (game.phase()) {
                case AWAITING_ROLL -> game.roll();
                case AWAITING_MOVE -> {
                    Move move = computer.chooseMove(game.legalMoves(), game.level(), game.players(), rng);
                    assertTrue(game.legalMoves().contains(move));
                    game.move(move.piece());
                }
                case AWAITING_ANSWER -> game.answer(computer.chooseAnswer(game.question().orElseThrow(), rng));
                case SHOWING_ANSWER -> game.continueAfterAnswer();
                case SHOWING_SURPRISE -> game.acknowledgeSurprise();
                case CHOOSING_VICTIM -> {
                    List<Piece> victims = game.surprise().orElseThrow().victims();
                    Piece victim = computer.chooseVictim(victims, rng);
                    assertTrue(victims.contains(victim));
                    game.chooseVictim(victim);
                }
                case SHOWING_NOTICE -> game.acknowledgeNotice();
                default -> fail("unexpected phase " + game.phase());
            }
        }
        return game.ranking().get(0);
    }

    /**
     * A seat without a skill is a person; a seat with one is a computer opponent that keeps its skill in the match.
     */
    @Test
    void aSeatIsAPersonOrAComputer() {
        Game game = new Game(Game.Level.EASY, Board.build(Game.Level.EASY, Board.Seat.forPlayers(2),
                new SplittableRandom(1)), List.of(new Player.Setup("Dana", Player.Color.PRESETS.get(0)),
                new Player.Setup("Robot 2", Player.Color.PRESETS.get(2), ComputerPlayer.Skill.HARD)),
                Dice.forLevel(Game.Level.EASY, new SplittableRandom(1)), new SplittableRandom(1), Clock.systemUTC());
        Player dana = game.players().stream().filter(p -> p.name().equals("Dana")).findFirst().orElseThrow();
        Player robot = game.players().stream().filter(p -> p.name().equals("Robot 2")).findFirst().orElseThrow();
        assertFalse(dana.isComputer());
        assertTrue(dana.computer().isEmpty());
        assertTrue(robot.isComputer());
        assertEquals(ComputerPlayer.Skill.HARD, robot.computer().orElseThrow());
    }

    /**
     * The better the skill, the more questions are answered right: about 35, 60 and 85 of 100. A wrong answer is always
     * one of the three wrong ones.
     */
    @Test
    void theSkillDecidesHowManyAnswersAreRight() {
        SplittableRandom rng = new SplittableRandom(7);
        int before = 0;
        for (ComputerPlayer.Skill skill : ComputerPlayer.Skill.values()) {
            int right = 0;
            for (int i = 0; i < 10_000; i++) {
                int answer = skill.strategy().chooseAnswer(QUESTION, rng);
                assertTrue(answer >= 0 && answer < Question.ANSWER_COUNT);
                right += answer == QUESTION.correctIndex() ? 1 : 0;
            }
            assertEquals(skill.strategy().knowledge() / 100.0, right / 10_000.0, 0.03, skill.name());
            assertTrue(right > before, skill + " knows more than the skill below it");
            before = right;
        }
    }

    /**
     * On every level of the game and with every skill, whole matches are played to their end with legal choices only.
     */
    @Test
    void wholeMatchesAreLegal() {
        for (Game.Level level : Game.Level.values()) {
            for (ComputerPlayer.Skill skill : ComputerPlayer.Skill.values()) {
                for (int seed = 0; seed < 8; seed++) {
                    play(match(level, seed, skill, ComputerPlayer.Skill.MEDIUM), new SplittableRandom(seed));
                }
            }
        }
    }

    /**
     * The skills are really different: over many matches the hard opponent beats the easy one clearly, and the hard one
     * is also better than the medium one. Both play each seat equally often.
     */
    @Test
    void aBetterSkillWinsMoreMatches() {
        assertTrue(winsOf(ComputerPlayer.Skill.MEDIUM, ComputerPlayer.Skill.EASY, 400) > 0.7, "medium against easy");
        assertTrue(winsOf(ComputerPlayer.Skill.HARD, ComputerPlayer.Skill.EASY, 40) > 0.7, "hard against easy");
        assertTrue(winsOf(ComputerPlayer.Skill.HARD, ComputerPlayer.Skill.MEDIUM, 120) > 0.55, "hard against medium");
    }

    /**
     * The hard opponent decides fast enough: the game never seems to hang while it thinks (NFR-10).
     */
    @Test
    void theHardOpponentThinksQuickly() {
        Game game = match(Game.Level.HARD, 5, ComputerPlayer.Skill.HARD, ComputerPlayer.Skill.HARD);
        SplittableRandom rng = new SplittableRandom(5);
        play(game, rng);
        Game next = match(Game.Level.HARD, 6, ComputerPlayer.Skill.HARD, ComputerPlayer.Skill.HARD);
        while (next.phase() != Game.Phase.AWAITING_MOVE || next.legalMoves().size() < 2) {
            switch (next.phase()) {
                case AWAITING_ROLL -> next.roll();
                case AWAITING_MOVE -> next.move(next.legalMoves().get(0).piece());
                case AWAITING_ANSWER -> next.answer(0);
                case SHOWING_ANSWER -> next.continueAfterAnswer();
                case SHOWING_SURPRISE -> next.acknowledgeSurprise();
                case CHOOSING_VICTIM -> next.chooseVictim(next.surprise().orElseThrow().victims().get(0));
                default -> next.acknowledgeNotice();
            }
        }
        long start = System.nanoTime();
        ComputerPlayer.Skill.HARD.strategy().chooseMove(next.legalMoves(), next.level(), next.players(), rng);
        long millis = (System.nanoTime() - start) / 1_000_000;
        assertTrue(millis < 500, millis + " ms");
    }

    /**
     * @return the share of matches the first skill wins against the second
     */
    private static double winsOf(ComputerPlayer.Skill better, ComputerPlayer.Skill worse, int matches) {
        long wins = IntStream.range(0, matches).parallel().filter(seed -> {
            boolean swapped = seed % 2 == 1;
            Game game = match(Game.Level.MEDIUM, 1000 + seed, swapped ? worse : better, swapped ? better : worse);
            return play(game, new SplittableRandom(seed)).computer().orElseThrow() == better;
        }).count();
        double share = (double) wins / matches;
        System.out.println(better + " against " + worse + ": wins " + Math.round(share * 100) + "%");
        return share;
    }
}
