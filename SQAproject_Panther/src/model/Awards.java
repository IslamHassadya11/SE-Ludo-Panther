package model;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * The four awards of a finished match, shown on the comic awards page of the game-over screen (US-05, FR-55). They are
 * worked out from the match statistics ({@link GameStats}):
 * <ul>
 *     <li>{@link Kind#MOST_RUTHLESS}: captured the most opponent panthers;</li>
 *     <li>{@link Kind#BIG_BRAIN}: answered the most questions right;</li>
 *     <li>{@link Kind#UNLUCKIEST}: had their panthers captured most often;</li>
 *     <li>{@link Kind#MARATHON}: walked the most squares.</li>
 * </ul>
 * Players who share the best value share the award. An award nobody earned (the best value is 0, for example no
 * capture at all) is left out.
 */
public final class Awards {

    /**
     * Only a static calculation; no objects of this class are created.
     */
    private Awards() {
    }

    /**
     * @param stats   the statistics of the match
     * @param players the players of the match
     * @return the awards that were earned, in the order of {@link Kind}
     */
    public static List<Award> of(GameStats stats, List<Player> players) {
        List<Award> awards = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            best(kind, players, value(kind, stats), stats).ifEarned(awards);
        }
        return List.copyOf(awards);
    }

    /**
     * What one award counts.
     */
    private static ToIntFunction<Player> value(Kind kind, GameStats stats) {
        return switch (kind) {
            case MOST_RUTHLESS -> stats::captures;
            case BIG_BRAIN -> stats::questionsRight;
            case UNLUCKIEST -> stats::timesCaptured;
            case MARATHON -> stats::squaresWalked;
        };
    }

    /**
     * The players with the highest value of one award.
     */
    private static Candidate best(Kind kind, List<Player> players, ToIntFunction<Player> value, GameStats stats) {
        int top = 0;
        List<Player> winners = new ArrayList<>();
        for (Player player : players) {
            int v = value.applyAsInt(player);
            if (v > top) {
                top = v;
                winners.clear();
                winners.add(player);
            } else if (v == top && v > 0) {
                winners.add(player);
            }
        }
        int asked = winners.isEmpty() || kind != Kind.BIG_BRAIN ? 0
                : stats.questionsRight(winners.get(0)) + stats.questionsWrong(winners.get(0));
        return new Candidate(kind, winners, top, asked);
    }

    /**
     * An award before it is known whether anybody earned it.
     */
    private record Candidate(Kind kind, List<Player> winners, int value, int asked) {

        /**
         * Adds the award to the list if somebody earned it.
         */
        void ifEarned(List<Award> awards) {
            if (value > 0) {
                awards.add(new Award(kind, winners, value, asked));
            }
        }
    }

    /**
     * The four awards.
     */
    public enum Kind {
        /** Captured the most opponent panthers. */
        MOST_RUTHLESS,
        /** Answered the most questions right. */
        BIG_BRAIN,
        /** Had their panthers captured most often. */
        UNLUCKIEST,
        /** Walked the most squares. */
        MARATHON
    }

    /**
     * One earned award.
     *
     * @param kind    which award
     * @param winners the player or players who share it
     * @param value   their value: captures, right answers, times captured or squares walked
     * @param asked   for {@link Kind#BIG_BRAIN}: how many questions the (first) winner was asked; otherwise 0
     */
    public record Award(Kind kind, List<Player> winners, int value, int asked) {

        /**
         * Keeps an unchangeable copy.
         */
        public Award {
            winners = List.copyOf(winners);
        }
    }
}
