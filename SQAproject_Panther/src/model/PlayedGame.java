package model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * One finished game as one player of it played it: what the Panther server keeps for the profile of that player and
 * what the profile page and My report are worked out from. It holds no names and no questions, only numbers.
 *
 * @param day          the day the game ended
 * @param level        its level
 * @param mode         how it was played
 * @param place        the place of the player, 1 to 4; in 2 vs 2 the winning pair is 1st and the other pair 2nd
 * @param players      how many players the game had
 * @param right        right answers by course topic, in the order of {@link Question.Topic}
 * @param wrong        wrong answers by course topic, in the same order
 * @param chomps       panthers of others the player ate
 * @param eaten        times a panther of the player was eaten
 * @param home         panthers the player brought home
 * @param sixes        sixes the player rolled
 * @param bestStreak   the most right answers in a row
 * @param lifelines    lifelines the player used
 * @param seconds      how long the game lasted
 * @param withComputer {@code true} if computer opponents played
 */
public record PlayedGame(LocalDate day, Game.Level level, Mode mode, int place, int players, List<Integer> right,
                         List<Integer> wrong, int chomps, int eaten, int home, int sixes, int bestStreak,
                         int lifelines, int seconds, boolean withComputer) {

    /** How a game was played, as the profile counts it. */
    public enum Mode {
        /** Every player for themselves, only people. */
        CLASSIC,
        /** 2 vs 2. */
        TEAMS,
        /** Elimination. */
        ELIMINATION,
        /** Against one or more computer players. */
        COMPUTER,
        /** A Chaos game. */
        CHAOS
    }

    /** The largest number one counter of a game may hold; larger ones are cut to it. */
    private static final int MOST = 999;
    private static final int TOPICS = Question.Topic.values().length;

    /**
     * Brings every number into its range, so a record that came over the network can be trusted to be a possible
     * game: the place is 1 to 4, the players 2 to 4, the counters 0 to 999, and there is one number for every topic.
     */
    public PlayedGame {
        place = Math.max(1, Math.min(4, place));
        players = Math.max(2, Math.min(4, players));
        right = topics(right);
        wrong = topics(wrong);
        chomps = counter(chomps);
        eaten = counter(eaten);
        home = Math.max(0, Math.min(4, home));
        sixes = counter(sixes);
        bestStreak = counter(bestStreak);
        lifelines = Math.max(0, Math.min(Game.Lifeline.values().length, lifelines));
        seconds = Math.max(0, Math.min(24 * 60 * 60, seconds));
    }

    private static int counter(int value) {
        return Math.max(0, Math.min(MOST, value));
    }

    private static List<Integer> topics(List<Integer> counts) {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < TOPICS; i++) {
            all.add(counts != null && i < counts.size() && counts.get(i) != null ? counter(counts.get(i)) : 0);
        }
        return Collections.unmodifiableList(all);
    }

    /**
     * @return how many questions the player answered right in this game
     */
    public int rightAnswers() {
        return right.stream().mapToInt(Integer::intValue).sum();
    }

    /**
     * @return how many questions the player answered wrong in this game
     */
    public int wrongAnswers() {
        return wrong.stream().mapToInt(Integer::intValue).sum();
    }

    /**
     * @return {@code true} if the player won this game
     */
    public boolean won() {
        return place == 1;
    }

    /**
     * @param day another day
     * @return this game with that day; the server uses its own day, not the one the game sent
     */
    public PlayedGame on(LocalDate day) {
        return new PlayedGame(day, level, mode, place, players, right, wrong, chomps, eaten, home, sixes, bestStreak,
                lifelines, seconds, withComputer);
    }

    /**
     * What one player did in a game that was played to the end.
     *
     * @param game   the game
     * @param player a player of it
     * @param day    the day it ended
     * @return the game as that player played it
     */
    public static PlayedGame of(Game game, Player player, LocalDate day) {
        GameStats stats = game.stats();
        int[] right = new int[TOPICS];
        int[] wrong = new int[TOPICS];
        for (Game.Answer answer : stats.answers()) {
            if (answer.player() == player && answer.question().topic() != null) {
                (answer.wasCorrect() ? right : wrong)[answer.question().topic().ordinal()]++;
            }
        }
        boolean computer = game.players().stream().anyMatch(p -> p.computer().isPresent());
        Mode mode = game.hasChaos() ? Mode.CHAOS : switch (game.mode()) {
            case TEAMS -> Mode.TEAMS;
            case ELIMINATION -> Mode.ELIMINATION;
            default -> computer ? Mode.COMPUTER : Mode.CLASSIC;
        };
        int place;
        if (game.winners().contains(player)) {
            place = 1;
        } else if (game.mode() == Game.Mode.TEAMS) {
            place = 2;
        } else {
            place = Math.max(2, game.ranking().indexOf(player) + 1);
        }
        return new PlayedGame(day, game.level(), mode, place, game.players().size(), list(right), list(wrong),
                stats.captures(player), stats.timesCaptured(player), player.finishedCount(), stats.sixes(player),
                game.bestStreak(player), game.lifelinesUsed(player), (int) game.elapsed().toSeconds(), computer);
    }

    private static List<Integer> list(int[] values) {
        List<Integer> list = new ArrayList<>();
        for (int value : values) {
            list.add(value);
        }
        return list;
    }

    /**
     * The achievements a list of games has earned, by the rules of the game's own achievements: a panther eaten, ten
     * right answers in one game, a win without being eaten, a win in under 15 minutes, a win of a Hard game, and a
     * right answer in every topic over all the games.
     *
     * @param games the games of one player
     * @return the achievements they earned
     */
    public static Set<Achievements.Achievement> achievements(List<PlayedGame> games) {
        Set<Achievements.Achievement> earned = EnumSet.noneOf(Achievements.Achievement.class);
        boolean[] topics = new boolean[TOPICS];
        for (PlayedGame game : games) {
            if (game.chomps() > 0) {
                earned.add(Achievements.Achievement.FIRST_BLOOD);
            }
            if (game.rightAnswers() >= Achievements.PROFESSOR_ANSWERS) {
                earned.add(Achievements.Achievement.PROFESSOR);
            }
            if (game.won() && game.eaten() == 0) {
                earned.add(Achievements.Achievement.UNTOUCHABLE);
            }
            if (game.won() && game.seconds() < Achievements.SPEEDY_TIME.toSeconds()) {
                earned.add(Achievements.Achievement.SPEEDY);
            }
            if (game.won() && game.level() == Game.Level.HARD) {
                earned.add(Achievements.Achievement.HARD_CORE);
            }
            for (int i = 0; i < TOPICS; i++) {
                topics[i] |= game.right().get(i) > 0;
            }
        }
        boolean all = true;
        for (boolean topic : topics) {
            all &= topic;
        }
        if (all) {
            earned.add(Achievements.Achievement.ALL_TOPICS);
        }
        return earned;
    }

    // ------------------------------------------------------------------ as one line of text

    /**
     * @return this game as one line of text without spaces, for the server's file and for the network
     */
    public String encode() {
        return String.join(";", day.toString(), level.name(), mode.name(), Integer.toString(place),
                Integer.toString(players), numbers(right), numbers(wrong), Integer.toString(chomps),
                Integer.toString(eaten), Integer.toString(home), Integer.toString(sixes),
                Integer.toString(bestStreak), Integer.toString(lifelines), Integer.toString(seconds),
                withComputer ? "1" : "0");
    }

    private static String numbers(List<Integer> values) {
        return String.join(".", values.stream().map(String::valueOf).toList());
    }

    /**
     * @param text a line written by {@link #encode()}
     * @return the game, or empty if the text is not a game
     */
    public static Optional<PlayedGame> decode(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String[] parts = text.strip().split(";", -1);
        if (parts.length != 15) {
            return Optional.empty();
        }
        try {
            return Optional.of(new PlayedGame(LocalDate.parse(parts[0]), Game.Level.valueOf(parts[1]),
                    Mode.valueOf(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4]), parse(parts[5]),
                    parse(parts[6]), Integer.parseInt(parts[7]), Integer.parseInt(parts[8]),
                    Integer.parseInt(parts[9]), Integer.parseInt(parts[10]), Integer.parseInt(parts[11]),
                    Integer.parseInt(parts[12]), Integer.parseInt(parts[13]), parts[14].equals("1")));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static List<Integer> parse(String numbers) {
        List<Integer> list = new ArrayList<>();
        for (String number : numbers.split("\\.")) {
            list.add(Integer.parseInt(number));
        }
        return list;
    }
}
