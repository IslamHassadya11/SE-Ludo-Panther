package model;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What every player did during a match: captures (and of whom), times captured, sixes, squares walked, questions
 * answered right and wrong, and surprises drawn. The game screen shows the captures live, the game-over screen
 * shows the whole table and "who ate who", and the awards are worked out from it ({@link Awards}). Read-only for
 * everyone else.
 * <p>Observer pattern (NFR-21): the statistics are an observer of the {@link Game}, like the screens. The game does
 * not count anything itself; it only announces what happened, and the statistics count it. So a new statistic is
 * added here without changing the rules of the game.
 */
public final class GameStats implements Game.Listener {

    private final Map<Player, Map<Counter, Integer>> counters = new HashMap<>();
    /** eaten.get(eater).get(victim) = how often the eater captured a panther of the victim. */
    private final Map<Player, Map<Player, Integer>> eaten = new HashMap<>();

    /** The counters kept for every player. */
    private enum Counter {
        CAPTURES, CAPTURED, SIXES, SQUARES, RIGHT, WRONG, SURPRISES
    }

    /** Every answer of the match, in the order it was given. */
    private final List<Game.Answer> answers = new ArrayList<>();

    /**
     * @param players the players of the match
     */
    GameStats(List<Player> players) {
        for (Player player : players) {
            counters.put(player, new EnumMap<>(Counter.class));
            eaten.put(player, new HashMap<>());
        }
    }

    // ------------------------------------------------------------------ what the game announces

    /**
     * Counts a 6, with the step die of a normal roll or of a surprise extra roll.
     *
     * @param player the player who rolled
     * @param roll   the roll
     */
    @Override
    public void diceRolled(Player player, Dice.Roll roll) {
        if (roll.isSix()) {
            recordSix(player);
        }
    }

    /**
     * Counts the squares a panther walked by a roll or a right answer, and every capture.
     *
     * @param result what happened
     */
    @Override
    public void pieceMoved(Move.Result result) {
        Move move = result.move();
        Player owner = move.piece().owner();
        if (move.kind() == Move.Kind.FULL || move.kind() == Move.Kind.STOP_BEFORE_BLOCK
                || move.kind() == Move.Kind.QUESTION_FORWARD) {
            recordSquaresWalked(owner, move.to() - move.from());
        }
        result.captured().forEach(victim -> recordCapture(owner, victim.owner()));
    }

    /**
     * Counts a right or a wrong answer.
     *
     * @param answer the answer
     */
    @Override
    public void questionAnswered(Game.Answer answer) {
        recordAnswer(answer.player(), answer.wasCorrect());
        answers.add(answer);
    }

    /**
     * @return every answer of the match in the order it was given, with its question, the player and the choice, so
     *         the questions can be reviewed after the match
     */
    public List<Game.Answer> answers() {
        return List.copyOf(answers);
    }

    /**
     * Counts a surprise square.
     *
     * @param event the surprise
     */
    @Override
    public void surpriseDrawn(Game.SurpriseEvent event) {
        recordSurprise(event.player());
    }

    // ------------------------------------------------------------------ updates

    /** @param player rolled a 6 with the step die */
    void recordSix(Player player) {
        add(player, Counter.SIXES, 1);
    }

    /**
     * @param player  the player whose panther moved forward
     * @param squares how many squares it moved
     */
    void recordSquaresWalked(Player player, int squares) {
        if (squares > 0) {
            add(player, Counter.SQUARES, squares);
        }
    }

    /**
     * @param eater  the player who captured
     * @param victim the player whose panther went back to its castle
     */
    void recordCapture(Player eater, Player victim) {
        add(eater, Counter.CAPTURES, 1);
        add(victim, Counter.CAPTURED, 1);
        eaten.get(eater).merge(victim, 1, Integer::sum);
    }

    /**
     * @param player  the player who answered
     * @param correct whether the answer was right
     */
    void recordAnswer(Player player, boolean correct) {
        add(player, correct ? Counter.RIGHT : Counter.WRONG, 1);
    }

    /** @param player stopped on a surprise square */
    void recordSurprise(Player player) {
        add(player, Counter.SURPRISES, 1);
    }

    /** Adds to one counter of one player. */
    private void add(Player player, Counter counter, int amount) {
        counters.get(player).merge(counter, amount, Integer::sum);
    }

    /** Reads one counter of one player; 0 for someone who is not in the match. */
    private int get(Player player, Counter counter) {
        Map<Counter, Integer> values = counters.get(player);
        return values == null ? 0 : values.getOrDefault(counter, 0);
    }

    // ------------------------------------------------------------------ queries

    /**
     * @param player a player of the match
     * @return how many opponent panthers this player captured
     */
    public int captures(Player player) {
        return get(player, Counter.CAPTURES);
    }

    /**
     * @param player a player of the match
     * @return how often this player's panthers were captured
     */
    public int timesCaptured(Player player) {
        return get(player, Counter.CAPTURED);
    }

    /**
     * @param eater  the capturing player
     * @param victim the captured player
     * @return how often the eater captured a panther of the victim
     */
    public int captures(Player eater, Player victim) {
        Map<Player, Integer> victims = eaten.get(eater);
        return victims == null ? 0 : victims.getOrDefault(victim, 0);
    }

    /**
     * @param player a player of the match
     * @return sixes rolled with the step die
     */
    public int sixes(Player player) {
        return get(player, Counter.SIXES);
    }

    /**
     * @param player a player of the match
     * @return squares moved forward by dice rolls and right answers
     */
    public int squaresWalked(Player player) {
        return get(player, Counter.SQUARES);
    }

    /**
     * @param player a player of the match
     * @return questions answered right
     */
    public int questionsRight(Player player) {
        return get(player, Counter.RIGHT);
    }

    /**
     * @param player a player of the match
     * @return questions answered wrong
     */
    public int questionsWrong(Player player) {
        return get(player, Counter.WRONG);
    }

    /**
     * @param player a player of the match
     * @return surprise squares this player stopped on
     */
    public int surprises(Player player) {
        return get(player, Counter.SURPRISES);
    }
}
