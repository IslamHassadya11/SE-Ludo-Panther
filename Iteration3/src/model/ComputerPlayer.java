package model;

import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Strategy pattern (NFR-21): how a computer opponent plays. A seat that is set to a computer on the setup screen keeps
 * one of the three {@link Skill skills}, and each skill has its own strategy behind this interface, so the game
 * controller asks "which move?", "which victim?" and "which answer?" without knowing who answers:
 * <ul>
 *     <li>{@link Beginner}: any legal move at random; knows few answers;</li>
 *     <li>{@link Steady}: goes home, captures or releases a panther when it can ({@link Move#chooseMove}); knows more
 *         than half of the answers;</li>
 *     <li>{@link Expert}: plays the next turns many times in its head for every move and takes the best one
 *         ({@link Lookahead}); knows most answers.</li>
 * </ul>
 * A strategy only chooses among what the rules allow, and it rolls the same dice as everyone else: the computer never
 * sees a roll before it is rolled. It does not replace the computer that plays one turn for an absent player (TD-15).
 */
public interface ComputerPlayer {

    /**
     * @param moves   the legal moves of the computer's player (not empty)
     * @param level   the level of the match, which decides its dice
     * @param players all players, in turn order
     * @param rng     random source
     * @return the move the computer plays, one of {@code moves}
     */
    Move chooseMove(List<Move> moves, Game.Level level, List<Player> players, RandomGenerator rng);

    /**
     * @param victims the opponent panthers the "move an opponent back" surprise may choose (not empty)
     * @param rng     random source
     * @return the panther that goes back, one of {@code victims}
     */
    Piece chooseVictim(List<Piece> victims, RandomGenerator rng);

    /**
     * @return how many of 100 questions the computer knows; the others it answers wrong
     */
    int knowledge();

    /**
     * Answers a question: right as often as {@link #knowledge()} says, otherwise one of the three wrong answers.
     *
     * @param question the question
     * @param rng      random source
     * @return the index of the chosen answer
     */
    default int chooseAnswer(Question question, RandomGenerator rng) {
        if (rng.nextInt(100) < knowledge()) {
            return question.correctIndex();
        }
        int wrong = rng.nextInt(Question.ANSWER_COUNT - 1);
        return wrong < question.correctIndex() ? wrong : wrong + 1;
    }

    /**
     * How good a computer opponent is, as chosen on the setup screen.
     */
    enum Skill {
        /** Plays at random. */
        EASY(new Beginner()),
        /** Plays sensibly. */
        MEDIUM(new Steady()),
        /** Thinks ahead. */
        HARD(new Expert());

        private final ComputerPlayer strategy;

        /**
         * @param strategy how this skill plays
         */
        Skill(ComputerPlayer strategy) {
            this.strategy = strategy;
        }

        /**
         * @return the strategy of this skill
         */
        public ComputerPlayer strategy() {
            return strategy;
        }
    }

    /**
     * The easy opponent: every legal move is as good as another.
     */
    final class Beginner implements ComputerPlayer {

        @Override
        public Move chooseMove(List<Move> moves, Game.Level level, List<Player> players, RandomGenerator rng) {
            return moves.get(rng.nextInt(moves.size()));
        }

        @Override
        public Piece chooseVictim(List<Piece> victims, RandomGenerator rng) {
            return victims.get(rng.nextInt(victims.size()));
        }

        @Override
        public int knowledge() {
            return 35;
        }
    }

    /**
     * The medium opponent: home first, then a capture, then a release, otherwise the panther that is furthest along.
     */
    final class Steady implements ComputerPlayer {

        @Override
        public Move chooseMove(List<Move> moves, Game.Level level, List<Player> players, RandomGenerator rng) {
            return Move.chooseMove(moves, players);
        }

        @Override
        public Piece chooseVictim(List<Piece> victims, RandomGenerator rng) {
            return Move.chooseVictim(victims);
        }

        @Override
        public int knowledge() {
            return 60;
        }
    }

    /**
     * The hard opponent: tries every move in its head before it plays one ({@link Lookahead}).
     */
    final class Expert implements ComputerPlayer {

        @Override
        public Move chooseMove(List<Move> moves, Game.Level level, List<Player> players, RandomGenerator rng) {
            return new Lookahead(level, players).best(moves, players.indexOf(moves.get(0).piece().owner()), rng);
        }

        @Override
        public Piece chooseVictim(List<Piece> victims, RandomGenerator rng) {
            return Move.chooseVictim(victims);
        }

        @Override
        public int knowledge() {
            return 85;
        }
    }
}
